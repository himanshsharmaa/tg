package com.astr.uncle.domain.repository

import com.astr.uncle.domain.models.FramePayload

interface FrameUploadRepository {
    suspend fun uploadFrame(payload: FramePayload): Result<Unit>
    suspend fun uploadFrameHttp(payload: FramePayload): Result<Unit>
    fun isWebSocketConnected(): Boolean
}
