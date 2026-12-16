/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.lib.resources.spaces.responses

import com.squareup.moshi.JsonClass

/**
 * Response of GET /index.php/apps/oco_spaces/api/v1/personal-spaces (oco_spaces server plugin, ownCloud 10).
 */
@JsonClass(generateAdapter = true)
data class OcoSpacesResponse(
    val spaces: List<OcoSpaceResponse>?,
    val canCreate: Boolean?,
)

@JsonClass(generateAdapter = true)
data class OcoSpaceResponse(
    val id: Long,
    val name: String,
    val description: String?,
    val createdBy: String?,
    val createdAt: Long?,
    val hasImage: Boolean?,
    val imageUpdatedAt: Long?,
    val role: String?,
    val path: String,
    val pinnedAt: Long?,
    val canEdit: Boolean?,
    val canDelete: Boolean?,
)
