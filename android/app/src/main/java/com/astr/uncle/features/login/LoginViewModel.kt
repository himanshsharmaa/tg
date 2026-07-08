package com.astr.uncle.features.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astr.uncle.domain.usecases.LoginUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUseCase: LoginUseCase
) : ViewModel() {

    sealed class LoginState {
        object Idle : LoginState()
        object Loading : LoginState()
        object Success : LoginState()
        data class Error(val message: String) : LoginState()
    }

    private val _state = MutableStateFlow<LoginState>(LoginState.Idle)
    val state: StateFlow<LoginState> = _state

    fun loginWithEmail(email: String, pass: String) {
        if (email.isBlank() || pass.isBlank()) {
            _state.value = LoginState.Error("Please enter email and password")
            return
        }
        _state.value = LoginState.Loading
        viewModelScope.launch {
            val result = loginUseCase(email, pass)
            if (result.isSuccess) {
                _state.value = LoginState.Success
            } else {
                _state.value = LoginState.Error(result.exceptionOrNull()?.message ?: "Login failed")
            }
        }
    }
}
