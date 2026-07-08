package com.astr.uncle.domain.usecases

import com.astr.uncle.domain.models.DetectionResult
import com.astr.uncle.domain.models.Evidence
import com.astr.uncle.domain.repository.EvidenceRepository
import javax.inject.Inject

class CaptureEvidenceUseCase @Inject constructor(
    private val evidenceRepository: EvidenceRepository
) {
    suspend operator fun invoke(result: DetectionResult, imageBytes: ByteArray): Result<Evidence> {
        return evidenceRepository.saveEvidence(result, imageBytes)
    }
}
