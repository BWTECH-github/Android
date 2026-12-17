/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.domain.spaces.usecases

import com.owncloud.android.domain.BaseUseCaseWithResult
import com.owncloud.android.domain.spaces.SpacesRepository

/**
 * Pins ([Params.pin] = true) or unpins a space of the oco_spaces server plugin (ownCloud 10) for the user.
 */
class PinOcoSpaceUseCase(
    private val spacesRepository: SpacesRepository
) : BaseUseCaseWithResult<Unit, PinOcoSpaceUseCase.Params>() {

    override fun run(params: Params) = spacesRepository.pinOcoSpace(params.accountName, params.spaceId, params.pin)

    data class Params(
        val accountName: String,
        val spaceId: Long,
        val pin: Boolean,
    )
}
