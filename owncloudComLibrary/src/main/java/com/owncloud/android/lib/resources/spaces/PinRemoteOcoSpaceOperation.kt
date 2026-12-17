/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.lib.resources.spaces

import com.owncloud.android.lib.common.OwnCloudClient
import com.owncloud.android.lib.common.http.HttpConstants
import com.owncloud.android.lib.common.http.methods.HttpBaseMethod
import com.owncloud.android.lib.common.http.methods.nonwebdav.DeleteMethod
import com.owncloud.android.lib.common.http.methods.nonwebdav.PutMethod
import com.owncloud.android.lib.common.operations.RemoteOperation
import com.owncloud.android.lib.common.operations.RemoteOperationResult
import com.owncloud.android.lib.resources.spaces.GetRemoteOcoSpacesOperation.Companion.OCO_SPACES_API_PATH
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.net.URL

/**
 * Pins ([pin] = true, PUT) or unpins ([pin] = false, DELETE) a space of the oco_spaces server plugin (ownCloud 10)
 * for the current user.
 */
class PinRemoteOcoSpaceOperation(
    private val spaceId: Long,
    private val pin: Boolean,
) : RemoteOperation<Unit>() {
    override fun run(client: OwnCloudClient): RemoteOperationResult<Unit> {
        val requestUrl = URL(
            client.baseUri.buildUpon()
                .appendEncodedPath("$OCO_SPACES_API_PATH/personal-spaces/$spaceId/pin")
                .build()
                .toString()
        )

        val method: HttpBaseMethod =
            if (pin) PutMethod(requestUrl, "{}".toRequestBody(HttpConstants.CONTENT_TYPE_JSON.toMediaType())) else DeleteMethod(requestUrl)
        method.apply {
            addRequestHeader(OCS_API_HEADER, OCS_API_HEADER_VALUE)
            addRequestHeader(ACCEPT_HEADER, HttpConstants.CONTENT_TYPE_JSON)
        }

        return try {
            val status = client.executeHttpMethod(method)
            val response = method.getResponseBodyAsString()

            if (status in HttpConstants.HTTP_OK..HttpConstants.HTTP_NO_CONTENT) {
                Timber.d("Successful response while ${if (pin) "pinning" else "unpinning"} oco space $spaceId: $response")
                RemoteOperationResult(RemoteOperationResult.ResultCode.OK)
            } else {
                Timber.e("Failed response while ${if (pin) "pinning" else "unpinning"} oco space $spaceId, status code: $status; response: $response")
                RemoteOperationResult(method)
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception while ${if (pin) "pinning" else "unpinning"} oco space $spaceId")
            RemoteOperationResult(e)
        }
    }

    companion object {
        private const val ACCEPT_HEADER = "Accept"
    }
}
