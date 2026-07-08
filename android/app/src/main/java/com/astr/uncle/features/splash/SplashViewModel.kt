package com.astr.uncle.features.splash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.core.security.SecurityChecker
import com.astr.uncle.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val securityChecker: SecurityChecker
) : ViewModel() {

    sealed class SplashState {
        object Loading : SplashState()
        object GoToLogin : SplashState()
        object GoToDashboard : SplashState()
        data class SecurityError(val reasons: List<String>) : SplashState()
    }

    private val _state = MutableStateFlow<SplashState>(SplashState.Loading)
    val state: StateFlow<SplashState> = _state

    init {
        checkInitialState()
    }

    private fun checkInitialState() {
        viewModelScope.launch {
            // Minimum splash time for branding
            delay(1500)

            // Auth Check - Bypassed to always navigate to Dashboard
            _state.value = SplashState.GoToDashboard
        }
    }
}
