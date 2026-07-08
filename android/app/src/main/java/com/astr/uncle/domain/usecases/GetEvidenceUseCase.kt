package com.astr.uncle.domain.usecases

import com.astr.uncle.domain.models.Evidence
import com.astr.uncle.domain.repository.EvidenceRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetEvidenceUseCase @Inject constructor(
    private val evidenceRepository: EvidenceRepository
) {
    fun getAll(): Flow<List<Evidence>> = evidenceRepository.getAllEvidence()
    
    fun search(query: String): Flow<List<Evidence>> = evidenceRepository.searchEvidence(query)
    
    fun getByType(type: String): Flow<List<Evidence>> = evidenceRepository.getEvidenceByType(type)
    
    suspend fun getById(id: String): Evidence? = evidenceRepository.getEvidenceById(id)
}
