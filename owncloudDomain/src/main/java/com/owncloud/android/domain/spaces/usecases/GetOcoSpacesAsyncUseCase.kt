/**
 * @copyright Copyright (c) 2026, BW-Tech GmbH
 * @license AGPL-3.0-only
 */
package com.owncloud.android.domain.spaces.usecases

import com.owncloud.android.domain.BaseUseCaseWithResult
import com.owncloud.android.domain.spaces.SpacesRepository
import com.owncloud.android.domain.spaces.model.OcoSpace

class GetOcoSpacesAsyncUseCase(
    private val spacesRepository: SpacesRepository
) : BaseUseCaseWithResult<List<OcoSpace>, GetOcoSpacesAsyncUseCase.Params>() {

    override fun run(params: Params): List<OcoSpace> = spacesRepository.getOcoSpaces(params.accountName)

    data class Params(val accountName: String)
}
