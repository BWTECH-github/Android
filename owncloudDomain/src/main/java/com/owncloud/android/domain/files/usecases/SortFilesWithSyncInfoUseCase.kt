/**
 * ownCloud Android client application
 *
 * @author Juan Carlos Garrote Gascón
 *
 * Copyright (C) 2022 ownCloud GmbH.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 2,
 * as published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.owncloud.android.domain.files.usecases

import com.owncloud.android.domain.BaseUseCase
import com.owncloud.android.domain.files.model.OCFileWithSyncInfo
import java.text.Collator
import java.util.Locale

class SortFilesWithSyncInfoUseCase : BaseUseCase<List<OCFileWithSyncInfo>, SortFilesWithSyncInfoUseCase.Params>() {

    override fun run(params: Params): List<OCFileWithSyncInfo> {
        val sortedFiles = when (params.sortType) {
            SortType.SORT_BY_NAME -> sortByName(params.listOfFiles, params.ascending)
            SortType.SORT_BY_SIZE -> sortBySize(params.listOfFiles, params.ascending)
            SortType.SORT_BY_DATE -> sortByDate(params.listOfFiles, params.ascending)
        }
        return params.remotePathAlwaysFirst?.let { remotePathAlwaysFirst ->
            sortedFiles.sortedByDescending { it.file.remotePath == remotePathAlwaysFirst }
        } ?: sortedFiles
    }

    private fun sortByName(listOfFiles: List<OCFileWithSyncInfo>, ascending: Boolean): List<OCFileWithSyncInfo> {
        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY   // Ignore accents and case
        }

        val nameComparator =
            if (ascending) compareBy<OCFileWithSyncInfo, String>(collator) { it.file.fileName }
            else compareByDescending(collator) { it.file.fileName }

        return listOfFiles.sortedWith(foldersFirst.then(nameComparator))
    }

    private fun sortBySize(listOfFiles: List<OCFileWithSyncInfo>, ascending: Boolean): List<OCFileWithSyncInfo> =
        listOfFiles.sortedWith(
            foldersFirst.then(
                if (ascending) compareBy<OCFileWithSyncInfo> { it.file.length }
                else compareByDescending<OCFileWithSyncInfo> { it.file.length }
            )
        )

    private fun sortByDate(listOfFiles: List<OCFileWithSyncInfo>, ascending: Boolean): List<OCFileWithSyncInfo> =
        listOfFiles.sortedWith(
            foldersFirst.then(
                if (ascending) compareBy<OCFileWithSyncInfo> { it.file.modificationTimestamp }
                else compareByDescending<OCFileWithSyncInfo> { it.file.modificationTimestamp }
            )
        )

    // Folders are always shown above the files, whatever the sort type and order
    private val foldersFirst = compareByDescending<OCFileWithSyncInfo> { it.file.isFolder }

    data class Params(
        val listOfFiles: List<OCFileWithSyncInfo>,
        val sortType: SortType,
        val ascending: Boolean,
        val remotePathAlwaysFirst: String? = null,
    )
}
