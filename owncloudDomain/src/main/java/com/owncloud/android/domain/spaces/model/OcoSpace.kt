/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.domain.spaces.model

/**
 * Space of the oco_spaces server plugin (ownCloud 10).
 *
 * Unlike oCIS spaces, an oco space is a regular folder inside the user's home ([path], e.g. "/Spaces/Test"),
 * so its files are reached through the normal WebDAV endpoint of the account.
 */
data class OcoSpace(
    val accountName: String,
    val id: Long,
    val name: String,
    val description: String?,
    val path: String,
    val createdAt: Long?,
    val hasImage: Boolean,
    val imageUpdatedAt: Long?,
    val role: String?,
    val isPinned: Boolean,
    val canEdit: Boolean,
    val canDelete: Boolean,
) {
    /** Remote path of the space folder as stored for [com.owncloud.android.domain.files.model.OCFile] folders (with trailing slash) */
    val folderRemotePath: String
        get() = if (path.endsWith("/")) path else "$path/"

    companion object {
        /** Folder in the user's home where the oco_spaces plugin places the folders of all spaces */
        const val SPACES_FOLDER_REMOTE_PATH = "/Spaces/"
    }
}
