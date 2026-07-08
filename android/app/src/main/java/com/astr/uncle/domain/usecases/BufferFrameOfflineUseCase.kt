package com.astr.uncle.domain.usecases

import com.astr.uncle.domain.models.FramePayload
import com.astr.uncle.domain.repository.BufferRepository
import javax.inject.Inject

class BufferFrameOfflineUseCase @Inject constructor(
    private val bufferRepository: BufferRepository
) {
    suspend operator fun invoke(payload: FramePayload): Result<Unit> {
        return bufferRepository.bufferFrame(payload)
    }
}
