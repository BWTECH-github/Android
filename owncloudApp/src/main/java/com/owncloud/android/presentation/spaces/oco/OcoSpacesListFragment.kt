/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.presentation.spaces.oco

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SearchView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.setFragmentResult
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.owncloud.android.R
import com.owncloud.android.databinding.FileOptionsBottomSheetFragmentBinding
import com.owncloud.android.databinding.SpacesListFragmentBinding
import com.owncloud.android.domain.availableoffline.model.AvailableOfflineStatus
import com.owncloud.android.domain.files.model.FileListOption
import com.owncloud.android.domain.files.model.FileMenuOption
import com.owncloud.android.domain.files.model.OCFile
import com.owncloud.android.domain.spaces.model.OcoSpace
import com.owncloud.android.extensions.collectLatestLifecycleFlow
import com.owncloud.android.extensions.showErrorInSnackbar
import com.owncloud.android.extensions.showMessageInSnackbar
import com.owncloud.android.extensions.toDrawableRes
import com.owncloud.android.extensions.toDrawableResId
import com.owncloud.android.extensions.toStringResId
import com.owncloud.android.extensions.toSubtitleStringRes
import com.owncloud.android.extensions.toTitleStringRes
import com.owncloud.android.presentation.common.BottomSheetFragmentItemView
import com.owncloud.android.presentation.common.UIResult
import com.owncloud.android.presentation.files.SortBottomSheetFragment
import com.owncloud.android.presentation.files.SortOptionsView
import com.owncloud.android.presentation.files.SortOrder
import com.owncloud.android.presentation.files.SortType
import com.owncloud.android.presentation.files.ViewType
import com.owncloud.android.presentation.files.operations.FileOperation
import com.owncloud.android.presentation.files.operations.FileOperationsViewModel
import com.owncloud.android.presentation.spaces.SpacesListFragment.Companion.BUNDLE_KEY_CLICK_SPACE
import com.owncloud.android.presentation.spaces.SpacesListFragment.Companion.REQUEST_KEY_CLICK_SPACE
import com.owncloud.android.presentation.spaces.oco.OcoSpacesListAdapter.OcoSpaceItem
import com.owncloud.android.presentation.spaces.oco.OcoSpacesListViewModel.SpaceFolderOption
import com.owncloud.android.ui.activity.FileDisplayActivity
import com.owncloud.android.ui.activity.FolderPickerActivity
import org.koin.androidx.viewmodel.ext.android.sharedViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf

/**
 * List of the spaces of the oco_spaces server plugin (ownCloud 10).
 * Clicking a space opens its folder in the file list, the same way as for oCIS spaces (REQUEST_KEY_CLICK_SPACE).
 */
class OcoSpacesListFragment : Fragment(), SearchView.OnQueryTextListener {

    private var _binding: SpacesListFragmentBinding? = null
    private val binding get() = _binding!!

    private val ocoSpacesListViewModel: OcoSpacesListViewModel by viewModel {
        parametersOf(requireArguments().getString(BUNDLE_ACCOUNT_NAME))
    }

    private val fileOperationsViewModel by sharedViewModel<FileOperationsViewModel>()

    private lateinit var ocoSpacesListAdapter: OcoSpacesListAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SpacesListFragmentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        initViews()
        subscribeToViewModels()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setSpacesLayout(newConfig)
    }

    private fun initViews() {
        setHasOptionsMenu(true)
        setSpacesLayout(resources.configuration)
        ocoSpacesListAdapter = OcoSpacesListAdapter(
            onSpaceClick = { ocoSpacesListViewModel.openSpace(it) },
            onSpaceLongClick = { showSpaceOptionsBottomSheet(it) },
        )
        binding.recyclerSpacesList.adapter = ocoSpacesListAdapter
        binding.fabCreateSpace.isVisible = false

        binding.swipeRefreshSpacesList.setOnRefreshListener {
            ocoSpacesListViewModel.refreshSpacesFromServer()
        }
        requireActivity().findViewById<SearchView>(R.id.root_toolbar_search_view)?.queryHint = getString(R.string.actionbar_search_space)
        initSortOptions()
    }

    /**
     * Sorting as in the file list: the same bar above the list and the same bottom sheet, without sorting by size
     * (spaces have none) and without the button for list or grid view. The search is the one in the toolbar.
     */
    private fun initSortOptions() {
        with(binding.ocoSpacesSortOptions) {
            isVisible = true
            selectAdditionalView(SortOptionsView.AdditionalView.HIDDEN)
            onSortOptionsListener = object : SortOptionsView.SortOptionsListener {
                override fun onSortTypeListener(sortType: SortType, sortOrder: SortOrder) {
                    SortBottomSheetFragment.newInstance(sortType, sortOrder, showSortBySize = false).apply {
                        sortDialogListener = object : SortBottomSheetFragment.SortDialogListener {
                            override fun onSortSelected(sortType: SortType) {
                                ocoSpacesListViewModel.updateSortType(sortType)
                            }
                        }
                    }.show(childFragmentManager, SortBottomSheetFragment.TAG)
                }

                override fun onViewTypeListener(viewType: ViewType) {}
            }
        }
    }

    private fun updateSortOptions(sortType: SortType, sortOrder: SortOrder) {
        with(binding.ocoSpacesSortOptions) {
            // The order is set after the type, as setting the same type again reverses the order in the view
            sortTypeSelected = sortType
            sortOrderSelected = sortOrder
        }
    }

    private fun subscribeToViewModels() {
        collectLatestLifecycleFlow(ocoSpacesListViewModel.spacesList) { uiState ->
            val spaces = uiState.filteredSpaces
            showOrHideEmptyView(isEmpty = spaces.isEmpty() && !uiState.refreshing)
            ocoSpacesListAdapter.setData(spaces.map { space -> OcoSpaceItem(space, uiState.spaceFolders[space.folderRemotePath]) })
            updateSortOptions(uiState.sortType, uiState.sortOrder)
            binding.swipeRefreshSpacesList.isRefreshing = uiState.refreshing
            uiState.error?.let { showErrorInSnackbar(R.string.spaces_sync_failed, it) }
        }

        collectLatestLifecycleFlow(ocoSpacesListViewModel.openSpaceFlow) { event ->
            event.getContentIfNotHandled()?.let { uiResult ->
                binding.syncProgressBar.isVisible = uiResult is UIResult.Loading
                binding.syncProgressBar.isIndeterminate = uiResult is UIResult.Loading
                when (uiResult) {
                    is UIResult.Success -> uiResult.data?.let { spaceFolder ->
                        setFragmentResult(REQUEST_KEY_CLICK_SPACE, bundleOf(BUNDLE_KEY_CLICK_SPACE to spaceFolder))
                    }
                    is UIResult.Error -> uiResult.error?.let { showErrorInSnackbar(R.string.oco_space_open_failed, it) }
                        ?: showMessageInSnackbar(getString(R.string.oco_space_open_failed))
                    is UIResult.Loading -> {}
                }
            }
        }

        collectLatestLifecycleFlow(ocoSpacesListViewModel.pinSpaceFlow) { event ->
            event.getContentIfNotHandled()?.let { uiResult ->
                binding.syncProgressBar.isVisible = uiResult is UIResult.Loading
                binding.syncProgressBar.isIndeterminate = uiResult is UIResult.Loading
                if (uiResult is UIResult.Error) {
                    val errorMessage = if (uiResult.data == false) R.string.oco_space_unpin_failed else R.string.oco_space_pin_failed
                    uiResult.error?.let { showErrorInSnackbar(errorMessage, it) } ?: showMessageInSnackbar(getString(errorMessage))
                }
            }
        }

        collectLatestLifecycleFlow(ocoSpacesListViewModel.spaceFolderActionFlow) { event ->
            event.getContentIfNotHandled()?.let { uiResult ->
                binding.syncProgressBar.isVisible = uiResult is UIResult.Loading
                binding.syncProgressBar.isIndeterminate = uiResult is UIResult.Loading
                when (uiResult) {
                    is UIResult.Success -> uiResult.data?.let { runSpaceFolderAction(it.spaceFolder, it.option) }
                    is UIResult.Error -> uiResult.error?.let { showErrorInSnackbar(R.string.oco_space_action_failed, it) }
                        ?: showMessageInSnackbar(getString(R.string.oco_space_action_failed))
                    is UIResult.Loading -> {}
                }
            }
        }
    }

    /** The folder of the space is handled exactly like a folder in the file list, see MainFileListFragment */
    private fun runSpaceFolderAction(spaceFolder: OCFile, option: SpaceFolderOption) {
        when (option) {
            // Downloads or updates all files of the folder, so there is no separate download option (as for folders in the file list)
            SpaceFolderOption.SYNC -> synchronizeSpaceFolder(spaceFolder)
            // The activity gets the picked target folder and copies the space folder (REQUEST_CODE__COPY_FILES)
            SpaceFolderOption.COPY -> {
                val action = Intent(activity, FolderPickerActivity::class.java)
                action.putParcelableArrayListExtra(FolderPickerActivity.EXTRA_FILES, arrayListOf(spaceFolder))
                action.putExtra(FolderPickerActivity.EXTRA_PICKER_MODE, FolderPickerActivity.PickerMode.COPY)
                requireActivity().startActivityForResult(action, FileDisplayActivity.REQUEST_CODE__COPY_FILES)
            }
            SpaceFolderOption.SET_AV_OFFLINE -> {
                fileOperationsViewModel.performOperation(FileOperation.SetFilesAsAvailableOffline(listOf(spaceFolder)))
                synchronizeSpaceFolder(spaceFolder)
            }
            SpaceFolderOption.UNSET_AV_OFFLINE ->
                fileOperationsViewModel.performOperation(FileOperation.UnsetFilesAsAvailableOffline(listOf(spaceFolder)))
            SpaceFolderOption.SET_FAVORITE ->
                fileOperationsViewModel.performOperation(FileOperation.SetFilesAsFavorite(listOf(spaceFolder)))
            SpaceFolderOption.UNSET_FAVORITE ->
                fileOperationsViewModel.performOperation(FileOperation.UnsetFilesAsFavorite(listOf(spaceFolder)))
        }
    }

    private fun synchronizeSpaceFolder(spaceFolder: OCFile) {
        fileOperationsViewModel.performOperation(
            FileOperation.SynchronizeFolderOperation(
                folderToSync = spaceFolder,
                accountName = spaceFolder.owner,
                isActionSetFolderAvailableOfflineOrSynchronize = true,
            )
        )
    }

    /**
     * Options of a space on long press, in the same bottom sheet as the options of a file.
     * Synchronize, available offline and favorite are run on the folder of the space, like in the file list,
     * then the space is pinned or unpinned, depending on its current state.
     */
    private fun showSpaceOptionsBottomSheet(space: OcoSpace) {
        val bottomSheetBinding = FileOptionsBottomSheetFragmentBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(bottomSheetBinding.root)

        with(bottomSheetBinding) {
            closeBottomSheet.setOnClickListener { dialog.dismiss() }
            thumbnailBottomSheet.setImageResource(R.drawable.ic_menu_space)

            val thumbnailPadding = resources.getDimensionPixelSize(R.dimen.standard_half_padding)
            thumbnailBottomSheet.setPadding(thumbnailPadding, thumbnailPadding, thumbnailPadding, thumbnailPadding)
            thumbnailBottomSheet.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.oco_space_options_icon))
            fileNameBottomSheet.text = space.name
            fileSizeBottomSheet.isVisible = false
            fileSeparatorBottomSheet.isVisible = false
            fileLastModBottomSheet.isVisible = false
            centerSpaceOptionsHeader(this)

            getSpaceFolderOptions(space).forEach { option ->
                val menuOption = option.toFileMenuOption()
                val optionView = BottomSheetFragmentItemView(requireContext()).apply {
                    itemIcon = ResourcesCompat.getDrawable(resources, menuOption.toDrawableResId(), null)
                    title = getString(menuOption.toStringResId())
                    setOnClickListener {
                        dialog.dismiss()
                        ocoSpacesListViewModel.runSpaceFolderAction(space, option)
                    }
                }
                fileOptionsBottomSheetLayout.addView(optionView)
            }

            val pinOptionView = BottomSheetFragmentItemView(requireContext()).apply {
                itemIcon = ResourcesCompat.getDrawable(resources, if (space.isPinned) R.drawable.ic_space_unpin else R.drawable.ic_space_pin, null)
                title = getString(if (space.isPinned) R.string.oco_space_unpin else R.string.oco_space_pin)
                setOnClickListener {
                    dialog.dismiss()
                    ocoSpacesListViewModel.setSpacePinned(space, pin = !space.isPinned)
                }
            }
            fileOptionsBottomSheetLayout.addView(pinOptionView)
        }

        val bottomSheetBehavior = BottomSheetBehavior.from(bottomSheetBinding.root.parent as View)
        // Same as for files: the sheet can only be closed, not dragged to another height
        bottomSheetBehavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState == BottomSheetBehavior.STATE_DRAGGING) {
                    bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) {}
        })
        dialog.setOnShowListener { bottomSheetBehavior.peekHeight = bottomSheetBinding.root.measuredHeight }
        dialog.show()
    }

    /**
     * Same rules as the file list for a single folder (FilterFileMenuOptionsUseCase): no synchronization while one is running,
     * available offline only for a folder not yet available offline by itself or through its parent.
     * While the folder of the space is not known yet, it was never browsed, so it is neither available offline nor a favorite.
     */
    private fun getSpaceFolderOptions(space: OcoSpace): List<SpaceFolderOption> {
        val spaceFolder = ocoSpacesListViewModel.spacesList.value.spaceFolders[space.folderRemotePath]
        val folder = spaceFolder?.file
        val offlineStatus = folder?.availableOfflineStatus ?: AvailableOfflineStatus.NOT_AVAILABLE_OFFLINE
        return buildList {
            if (spaceFolder?.isSynchronizing != true) {
                add(SpaceFolderOption.SYNC)
                add(SpaceFolderOption.COPY)
            }
            when (offlineStatus) {
                AvailableOfflineStatus.NOT_AVAILABLE_OFFLINE -> if (spaceFolder?.isSynchronizing != true) add(SpaceFolderOption.SET_AV_OFFLINE)
                AvailableOfflineStatus.AVAILABLE_OFFLINE -> add(SpaceFolderOption.UNSET_AV_OFFLINE)
                AvailableOfflineStatus.AVAILABLE_OFFLINE_PARENT -> {}
            }
            add(if (folder?.favorite == true) SpaceFolderOption.UNSET_FAVORITE else SpaceFolderOption.SET_FAVORITE)
        }
    }

    private fun SpaceFolderOption.toFileMenuOption(): FileMenuOption = when (this) {
        SpaceFolderOption.SYNC -> FileMenuOption.SYNC
        SpaceFolderOption.COPY -> FileMenuOption.COPY
        SpaceFolderOption.SET_AV_OFFLINE -> FileMenuOption.SET_AV_OFFLINE
        SpaceFolderOption.UNSET_AV_OFFLINE -> FileMenuOption.UNSET_AV_OFFLINE
        SpaceFolderOption.SET_FAVORITE -> FileMenuOption.SET_FAVORITE
        SpaceFolderOption.UNSET_FAVORITE -> FileMenuOption.UNSET_FAVORITE
    }

    /**
     * The file options layout aligns everything to the top, made for a file name with size and date below it.
     * A space only shows its name, so the name row gets at least the height of the icon with the text centered,
     * icon and close button are centered on that row, and the divider goes closely below it.
     */
    private fun centerSpaceOptionsHeader(bottomSheetBinding: FileOptionsBottomSheetFragmentBinding) {
        with(bottomSheetBinding) {
            fileNameBottomSheet.minHeight = resources.getDimensionPixelSize(R.dimen.file_icon_size_bottom_sheet)
            fileNameBottomSheet.gravity = Gravity.CENTER_VERTICAL

            listOf(thumbnailBottomSheet, closeBottomSheet).forEach { view ->
                view.updateLayoutParams<ConstraintLayout.LayoutParams> {
                    topToTop = fileNameBottomSheet.id
                    bottomToBottom = fileNameBottomSheet.id
                }
            }
            divider.updateLayoutParams<ConstraintLayout.LayoutParams> {
                topToBottom = fileNameBottomSheet.id
                topMargin = resources.getDimensionPixelSize(R.dimen.standard_half_margin)
            }
        }
    }

    private fun showOrHideEmptyView(isEmpty: Boolean) {
        binding.recyclerSpacesList.isVisible = !isEmpty
        with(binding.emptyDataParent) {
            root.isVisible = isEmpty
            listEmptyDatasetIcon.setImageResource(FileListOption.SPACES_LIST.toDrawableRes())
            listEmptyDatasetTitle.setText(FileListOption.SPACES_LIST.toTitleStringRes())
            listEmptyDatasetSubTitle.setText(FileListOption.SPACES_LIST.toSubtitleStringRes())
        }
    }

    private fun setSpacesLayout(config: Configuration) {
        val layoutColumns = if (config.orientation == Configuration.ORIENTATION_LANDSCAPE) 3 else 2
        binding.recyclerSpacesList.layoutManager = GridLayoutManager(requireContext(), layoutColumns)
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        super.onCreateOptionsMenu(menu, inflater)
        (menu.findItem(R.id.action_search)?.actionView as? SearchView)?.run {
            setOnQueryTextListener(this@OcoSpacesListFragment)
            queryHint = resources.getString(R.string.actionbar_search_space)
        }
        menu.findItem(R.id.action_share_current_folder)?.itemId?.let { menu.removeItem(it) }
    }

    override fun onQueryTextSubmit(query: String?): Boolean = false

    override fun onQueryTextChange(newText: String?): Boolean {
        newText?.let { ocoSpacesListViewModel.updateSearchFilter(it) }
        return true
    }

    fun setSearchListener(searchView: SearchView) {
        searchView.setOnQueryTextListener(this)
    }

    companion object {
        private const val BUNDLE_ACCOUNT_NAME = "accountName"

        fun newInstance(accountName: String): OcoSpacesListFragment =
            OcoSpacesListFragment().apply { arguments = bundleOf(BUNDLE_ACCOUNT_NAME to accountName) }
    }
}
