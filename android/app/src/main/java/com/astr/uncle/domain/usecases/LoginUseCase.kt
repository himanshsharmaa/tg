package com.astr.uncle.domain.usecases

import com.astr.uncle.domain.models.UserSession
import com.astr.uncle.domain.repository.AuthRepository
import javax.inject.Inject

class LoginUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke(email: String, password: String): Result<UserSession> {
        return authRepository.loginWithEmail(email, password)
    }
}
