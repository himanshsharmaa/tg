package com.astr.uncle.domain.usecases

import com.astr.uncle.domain.repository.AuthRepository
import javax.inject.Inject

class RefreshTokenUseCase @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend operator fun invoke(): Result<String> {
        return authRepository.refreshToken()
    }
}
