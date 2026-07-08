package com.astr.uncle.features.evidence

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.domain.models.Evidence
import com.astr.uncle.domain.repository.EvidenceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EvidenceViewModel @Inject constructor(
    private val evidenceRepository: EvidenceRepository
) : ViewModel() {

    private val _evidenceList = MutableStateFlow<List<Evidence>>(emptyList())
    val evidenceList: StateFlow<List<Evidence>> = _evidenceList

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    init {
        evidenceRepository.getAllEvidence()
            .onEach { list -> _evidenceList.value = list }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            try {
                evidenceRepository.syncEvidenceFromServer()
            } catch (e: Exception) {
                // Log or handle silently
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        // Implement debounced search if needed
    }

    suspend fun downloadImage(url: String): ByteArray? {
        return evidenceRepository.downloadImage(url)
    }

    suspend fun downloadExportZip(violationType: String? = null, isValidated: Boolean? = null): ByteArray? {
        return evidenceRepository.downloadExportZip(violationType, isValidated)
    }
}
