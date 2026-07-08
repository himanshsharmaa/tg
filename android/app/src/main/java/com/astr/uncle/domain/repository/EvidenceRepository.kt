package com.astr.uncle.domain.repository

import com.astr.uncle.domain.models.DetectionResult
import com.astr.uncle.domain.models.Evidence
import kotlinx.coroutines.flow.Flow

interface EvidenceRepository {
    suspend fun saveEvidence(result: DetectionResult, imageBytes: ByteArray): Result<Evidence>
    fun getAllEvidence(): Flow<List<Evidence>>
    fun searchEvidence(query: String): Flow<List<Evidence>>
    fun getEvidenceByType(violationType: String): Flow<List<Evidence>>
    suspend fun getEvidenceById(id: String): Evidence?
    suspend fun deleteEvidence(id: String)
    fun getTotalCountFlow(): Flow<Int>
    suspend fun getTodayCount(): Int
    suspend fun getCountByType(type: String): Int
    suspend fun syncEvidenceFromServer(): Result<Unit>
    suspend fun downloadImage(url: String): ByteArray?
    suspend fun downloadExportZip(violationType: String? = null, isValidated: Boolean? = null): ByteArray?
}
