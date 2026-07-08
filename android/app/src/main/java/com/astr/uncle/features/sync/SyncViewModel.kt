package com.astr.uncle.features.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.domain.models.SyncStatus
import com.astr.uncle.domain.repository.BufferRepository
import com.astr.uncle.domain.usecases.SyncBufferedFramesUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SyncViewModel @Inject constructor(
    bufferRepository: BufferRepository,
    private val syncBufferedFramesUseCase: SyncBufferedFramesUseCase
) : ViewModel() {

    val syncStatus: StateFlow<SyncStatus> = bufferRepository.getSyncStatusFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SyncStatus())

    fun triggerSync() {
        viewModelScope.launch {
            syncBufferedFramesUseCase()
        }
    }
}
