/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.lib.resources.spaces

import com.owncloud.android.lib.common.OwnCloudClient
import com.owncloud.android.lib.common.http.HttpConstants
import com.owncloud.android.lib.common.http.methods.nonwebdav.GetMethod
import com.owncloud.android.lib.common.operations.RemoteOperation
import com.owncloud.android.lib.common.operations.RemoteOperationResult
import com.owncloud.android.lib.resources.spaces.responses.OcoSpacesResponse
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import timber.log.Timber
import java.net.URL

/**
 * Gets the spaces the current user is a member of from the oco_spaces server plugin (ownCloud 10).
 */
class GetRemoteOcoSpacesOperation : RemoteOperation<OcoSpacesResponse>() {
    override fun run(client: OwnCloudClient): RemoteOperationResult<OcoSpacesResponse> {
        val requestUri = client.baseUri.buildUpon()
            .appendEncodedPath(PERSONAL_SPACES_PATH)
            .build()

        val getMethod = GetMethod(URL(requestUri.toString())).apply {
            addRequestHeader(OCS_API_HEADER, OCS_API_HEADER_VALUE)
            addRequestHeader(ACCEPT_HEADER, HttpConstants.CONTENT_TYPE_JSON)
        }

        return try {
            val status = client.executeHttpMethod(getMethod)
            val response = getMethod.getResponseBodyAsString()

            if (status == HttpConstants.HTTP_OK) {
                Timber.d("Successful response: $response")
                RemoteOperationResult<OcoSpacesResponse>(RemoteOperationResult.ResultCode.OK).apply {
                    data = parseResponse(response)
                }
            } else {
                Timber.e("Failed response while getting oco spaces, status code: $status; response message: $response")
                RemoteOperationResult(getMethod)
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception while getting oco spaces")
            RemoteOperationResult(e)
        }
    }

    private fun parseResponse(response: String?): OcoSpacesResponse {
        val adapter: JsonAdapter<OcoSpacesResponse> = Moshi.Builder().build().adapter(OcoSpacesResponse::class.java)
        return response?.let { adapter.fromJson(it) } ?: OcoSpacesResponse(spaces = emptyList(), canCreate = false)
    }

    companion object {
        const val OCO_SPACES_API_PATH = "index.php/apps/oco_spaces/api/v1"
        private const val PERSONAL_SPACES_PATH = "$OCO_SPACES_API_PATH/personal-spaces"
        private const val ACCEPT_HEADER = "Accept"
    }
}
