/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.presentation.spaces.oco

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.owncloud.android.data.providers.SharedPreferencesProvider
import com.owncloud.android.domain.UseCaseResult
import com.owncloud.android.domain.files.model.OCFile
import com.owncloud.android.domain.files.model.OCFile.Companion.ROOT_PATH
import com.owncloud.android.domain.files.model.OCFileWithSyncInfo
import com.owncloud.android.domain.files.usecases.GetFileByRemotePathUseCase
import com.owncloud.android.domain.files.usecases.GetFolderContentAsStreamUseCase
import com.owncloud.android.domain.spaces.model.OcoSpace
import com.owncloud.android.domain.spaces.usecases.GetOcoSpacesAsyncUseCase
import com.owncloud.android.domain.spaces.usecases.GetPersonalSpaceForAccountUseCase
import com.owncloud.android.domain.spaces.usecases.PinOcoSpaceUseCase
import com.owncloud.android.domain.utils.Event
import com.owncloud.android.presentation.common.UIResult
import com.owncloud.android.presentation.files.SortOrder
import com.owncloud.android.presentation.files.SortType
import com.owncloud.android.providers.CoroutinesDispatcherProvider
import com.owncloud.android.usecases.synchronization.SynchronizeFolderUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Lists the spaces of the oco_spaces server plugin (ownCloud 10) and resolves the folder of a space to open it
 * or to run an option of the long press on it (synchronize, available offline, favorite).
 */
class OcoSpacesListViewModel(
    private val getOcoSpacesAsyncUseCase: GetOcoSpacesAsyncUseCase,
    private val pinOcoSpaceUseCase: PinOcoSpaceUseCase,
    private val getPersonalSpaceForAccountUseCase: GetPersonalSpaceForAccountUseCase,
    private val getFileByRemotePathUseCase: GetFileByRemotePathUseCase,
    private val getFolderContentAsStreamUseCase: GetFolderContentAsStreamUseCase,
    private val synchronizeFolderUseCase: SynchronizeFolderUseCase,
    private val coroutinesDispatcherProvider: CoroutinesDispatcherProvider,
    private val sharedPreferencesProvider: SharedPreferencesProvider,
    private val accountName: String,
) : ViewModel() {

    private val _spacesList = MutableStateFlow(
        OcoSpacesListUiState(
            sortType = SortType.entries.getOrNull(sharedPreferencesProvider.getInt(PREF_OCO_SPACES_SORT_TYPE, DEFAULT_SORT_TYPE.ordinal))
                ?: DEFAULT_SORT_TYPE,
            sortOrder = SortOrder.entries.getOrNull(sharedPreferencesProvider.getInt(PREF_OCO_SPACES_SORT_ORDER, DEFAULT_SORT_ORDER.ordinal))
                ?: DEFAULT_SORT_ORDER,
        )
    )
    val spacesList: StateFlow<OcoSpacesListUiState> = _spacesList

    private val _openSpaceFlow = MutableSharedFlow<Event<UIResult<OCFile>>>()
    val openSpaceFlow: SharedFlow<Event<UIResult<OCFile>>> = _openSpaceFlow

    private val _pinSpaceFlow = MutableSharedFlow<Event<UIResult<Boolean>>>()
    val pinSpaceFlow: SharedFlow<Event<UIResult<Boolean>>> = _pinSpaceFlow

    private val _spaceFolderActionFlow = MutableSharedFlow<Event<UIResult<SpaceFolderAction>>>()
    val spaceFolderActionFlow: SharedFlow<Event<UIResult<SpaceFolderAction>>> = _spaceFolderActionFlow

    private var observeSpaceFoldersJob: Job? = null

    init {
        refreshSpacesFromServer()
    }

    fun refreshSpacesFromServer() {
        viewModelScope.launch(coroutinesDispatcherProvider.io) {
            _spacesList.update { it.copy(refreshing = true) }
            when (val result = getOcoSpacesAsyncUseCase(GetOcoSpacesAsyncUseCase.Params(accountName))) {
                is UseCaseResult.Success -> {
                    _spacesList.update { it.copy(spaces = result.data, refreshing = false, error = null) }
                    observeSpaceFolders(result.data)
                }
                is UseCaseResult.Error -> _spacesList.update { it.copy(refreshing = false, error = result.throwable) }
            }
        }
    }

    fun updateSearchFilter(newSearchFilter: String) {
        _spacesList.update { it.copy(searchFilter = newSearchFilter) }
    }

    fun updateSortType(newSortType: SortType) {
        _spacesList.update {
            val newSortOrder = if (newSortType == it.sortType) it.sortOrder.getOppositeSortOrder() else it.sortOrder
            sharedPreferencesProvider.putInt(PREF_OCO_SPACES_SORT_TYPE, newSortType.ordinal)
            sharedPreferencesProvider.putInt(PREF_OCO_SPACES_SORT_ORDER, newSortOrder.ordinal)
            it.copy(sortType = newSortType, sortOrder = newSortOrder)
        }
    }

    /** Pins or unpins [ocoSpace] on the server and, on success, updates it in the list (pinned spaces are listed first) */
    fun setSpacePinned(ocoSpace: OcoSpace, pin: Boolean) {
        viewModelScope.launch(coroutinesDispatcherProvider.io) {
            _pinSpaceFlow.emit(Event(UIResult.Loading()))
            when (val result = pinOcoSpaceUseCase(PinOcoSpaceUseCase.Params(accountName, ocoSpace.id, pin))) {
                is UseCaseResult.Success -> {
                    _spacesList.update { uiState ->
                        uiState.copy(spaces = uiState.spaces.map { space -> if (space.id == ocoSpace.id) space.copy(isPinned = pin) else space })
                    }
                    _pinSpaceFlow.emit(Event(UIResult.Success(pin)))
                }
                is UseCaseResult.Error -> {
                    Timber.e(result.throwable, "Could not ${if (pin) "pin" else "unpin"} space ${ocoSpace.name}")
                    _pinSpaceFlow.emit(Event(UIResult.Error(result.throwable, pin)))
                }
            }
        }
    }

    fun openSpace(ocoSpace: OcoSpace) {
        viewModelScope.launch(coroutinesDispatcherProvider.io) {
            _openSpaceFlow.emit(Event(UIResult.Loading()))
            when (val result = resolveSpaceFolder(ocoSpace)) {
                is UseCaseResult.Success -> _openSpaceFlow.emit(Event(UIResult.Success(result.data)))
                is UseCaseResult.Error -> _openSpaceFlow.emit(Event(UIResult.Error(result.throwable)))
            }
        }
    }

    /**
     * Gets the current folder of [ocoSpace] from the database, so that the fragment runs [option] on it
     * the same way as the file list does for a folder.
     */
    fun runSpaceFolderAction(ocoSpace: OcoSpace, option: SpaceFolderOption) {
        viewModelScope.launch(coroutinesDispatcherProvider.io) {
            _spaceFolderActionFlow.emit(Event(UIResult.Loading()))
            when (val result = resolveSpaceFolder(ocoSpace)) {
                is UseCaseResult.Success -> _spaceFolderActionFlow.emit(Event(UIResult.Success(SpaceFolderAction(result.data, option))))
                is UseCaseResult.Error -> _spaceFolderActionFlow.emit(Event(UIResult.Error(result.throwable)))
            }
        }
    }

    /**
     * The space is a regular folder in the user's home. If it was never browsed it is not in the database yet,
     * so its parent folders are refreshed first to get it (same approach as when opening a file by its remote id).
     */
    private fun resolveSpaceFolder(ocoSpace: OcoSpace): UseCaseResult<OCFile> {
        val spaceId = getPersonalSpaceId()
        val remotePath = ocoSpace.folderRemotePath

        getFolder(remotePath, spaceId)?.let { return UseCaseResult.Success(it) }

        getParentPaths(remotePath).forEach { parentPath ->
            val syncResult = refreshFolder(parentPath, spaceId)
            if (syncResult is UseCaseResult.Error) {
                Timber.e(syncResult.throwable, "Could not refresh $parentPath to get the folder of space ${ocoSpace.name}")
                return UseCaseResult.Error(syncResult.throwable)
            }
        }

        return getFolder(remotePath, spaceId)?.let { UseCaseResult.Success(it) } ?: run {
            Timber.e("Folder $remotePath of space ${ocoSpace.name} not found")
            UseCaseResult.Error(IllegalStateException("Folder $remotePath of space ${ocoSpace.name} not found"))
        }
    }

    /**
     * Observes the folders of [spaces] in the database, to show on the cards whether a space is synchronizing,
     * available offline or a favorite. The folders are read as content of their parent folders (usually "/Spaces/"),
     * which are refreshed from the server first, so that spaces never browsed and favorites set elsewhere are shown too.
     */
    private fun observeSpaceFolders(spaces: List<OcoSpace>) {
        observeSpaceFoldersJob?.cancel()
        observeSpaceFoldersJob = viewModelScope.launch(coroutinesDispatcherProvider.io) {
            val spaceId = getPersonalSpaceId()
            val parentPaths = spaces.mapNotNull { space -> getParentPaths(space.folderRemotePath).lastOrNull() }.distinct()

            val parentFolderFlows = parentPaths.mapNotNull { parentPath ->
                // Its ancestors have to be in the database before the parent folder itself can be refreshed
                if (getFolder(parentPath, spaceId) == null) {
                    getParentPaths(parentPath).forEach { ancestorPath -> refreshFolder(ancestorPath, spaceId) }
                }
                val syncResult = refreshFolder(parentPath, spaceId)
                if (syncResult is UseCaseResult.Error) {
                    Timber.w(syncResult.throwable, "Could not refresh $parentPath to show the state of the spaces in it")
                }
                getFolder(parentPath, spaceId)?.id?.let { parentFolderId ->
                    getFolderContentAsStreamUseCase(GetFolderContentAsStreamUseCase.Params(parentFolderId))
                }
            }
            if (parentFolderFlows.isEmpty()) return@launch

            combine(parentFolderFlows) { folderContents -> folderContents.flatMap { it } }.collect { files ->
                val spaceFolders = files.filter { it.file.isFolder }.associateBy { it.file.remotePath }
                _spacesList.update { it.copy(spaceFolders = spaceFolders) }
            }
        }
    }

    private fun getPersonalSpaceId(): String? =
        getPersonalSpaceForAccountUseCase(GetPersonalSpaceForAccountUseCase.Params(accountName))?.root?.id

    private fun refreshFolder(remotePath: String, spaceId: String?) =
        synchronizeFolderUseCase(
            SynchronizeFolderUseCase.Params(
                remotePath = remotePath,
                accountName = accountName,
                spaceId = spaceId,
                syncMode = SynchronizeFolderUseCase.SyncFolderMode.REFRESH_FOLDER,
            )
        )

    private fun getFolder(remotePath: String, spaceId: String?): OCFile? =
        getFileByRemotePathUseCase(GetFileByRemotePathUseCase.Params(owner = accountName, remotePath = remotePath, spaceId = spaceId))
            .getDataOrNull()

    /** "/Spaces/Test/" -> ["/", "/Spaces/"] */
    private fun getParentPaths(folderRemotePath: String): List<String> {
        val segments = folderRemotePath.trim('/').split('/').filter { it.isNotEmpty() }
        return (0 until segments.size).map { depth ->
            if (depth == 0) ROOT_PATH else ROOT_PATH + segments.take(depth).joinToString("/") + "/"
        }
    }

    /** Options of the long press on a space that are run on the folder of the space */
    enum class SpaceFolderOption { SYNC, COPY, SET_AV_OFFLINE, UNSET_AV_OFFLINE, SET_FAVORITE, UNSET_FAVORITE }

    data class SpaceFolderAction(val spaceFolder: OCFile, val option: SpaceFolderOption)

    data class OcoSpacesListUiState(
        val spaces: List<OcoSpace> = emptyList(),
        /** Folders of the spaces with their sync state, by remote path (see [OcoSpace.folderRemotePath]) */
        val spaceFolders: Map<String, OCFileWithSyncInfo> = emptyMap(),
        val refreshing: Boolean = false,
        val error: Throwable? = null,
        val searchFilter: String = "",
        val sortType: SortType = DEFAULT_SORT_TYPE,
        val sortOrder: SortOrder = DEFAULT_SORT_ORDER,
    ) {
        /** Spaces matching [searchFilter] in name or description, pinned ones first, then by [sortType] and [sortOrder] */
        val filteredSpaces: List<OcoSpace>
            get() {
                val query = searchFilter.trim()
                val matchingSpaces = if (query.isEmpty()) spaces else spaces.filter { space ->
                    space.name.contains(query, ignoreCase = true) || space.description?.contains(query, ignoreCase = true) == true
                }
                return matchingSpaces.sortedWith(compareBy<OcoSpace> { space -> !space.isPinned }.then(spacesComparator()))
            }

        private fun spacesComparator(): Comparator<OcoSpace> {
            val ascending: Comparator<OcoSpace> = when (sortType) {
                // Spaces have no size, the bottom sheet does not offer it: sorted by name then
                SortType.SORT_TYPE_BY_NAME, SortType.SORT_TYPE_BY_SIZE ->
                    compareBy<OcoSpace, String>(String.CASE_INSENSITIVE_ORDER) { space -> space.name }.thenBy { space -> space.id }
                // Spaces without creation date count as oldest, the id keeps the creation order among equal dates
                SortType.SORT_TYPE_BY_DATE ->
                    compareBy<OcoSpace> { space -> space.createdAt ?: Long.MIN_VALUE }.thenBy { space -> space.id }
            }
            return if (sortOrder == SortOrder.SORT_ORDER_ASCENDING) ascending else ascending.reversed()
        }
    }

    companion object {
        // Newest spaces first
        private val DEFAULT_SORT_TYPE = SortType.SORT_TYPE_BY_DATE
        private val DEFAULT_SORT_ORDER = SortOrder.SORT_ORDER_DESCENDING

        private const val PREF_OCO_SPACES_SORT_TYPE = "PREF_OCO_SPACES_SORT_TYPE"
        private const val PREF_OCO_SPACES_SORT_ORDER = "PREF_OCO_SPACES_SORT_ORDER"
    }
}
