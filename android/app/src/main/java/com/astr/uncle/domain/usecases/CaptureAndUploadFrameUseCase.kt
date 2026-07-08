package com.astr.uncle.domain.usecases

import com.astr.uncle.domain.models.FramePayload
import com.astr.uncle.domain.repository.FrameUploadRepository
import timber.log.Timber
import javax.inject.Inject

class CaptureAndUploadFrameUseCase @Inject constructor(
    private val frameUploadRepository: FrameUploadRepository
) {
    suspend operator fun invoke(payload: FramePayload): Result<Unit> {
        return if (frameUploadRepository.isWebSocketConnected()) {
            frameUploadRepository.uploadFrame(payload)
        } else {
            Timber.w("CaptureAndUploadFrameUseCase: WebSocket disconnected, uploading via HTTP fallback")
            frameUploadRepository.uploadFrameHttp(payload)
        }
    }
}
