package com.astr.uncle.core.network

import com.astr.uncle.core.security.TokenStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * OkHttp interceptor that injects the JWT Bearer token into every request.
 * On receiving HTTP 401, triggers a token refresh before retrying once.
 */
class AuthInterceptor @Inject constructor(
    private val tokenStore: TokenStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = runBlocking { tokenStore.getAccessToken() }

        val request = chain.request().newBuilder().apply {
            if (!token.isNullOrBlank()) {
                header("Authorization", "Bearer $token")
            }
            header("Accept", "application/json")
            header("Content-Type", "application/json")
        }.build()

        val response = chain.proceed(request)

        // On 401, attempt token refresh once
        if (response.code == 401) {
            response.close()
            val refreshed = runBlocking { tokenStore.refreshTokenIfNeeded() }
            if (refreshed) {
                val newToken = runBlocking { tokenStore.getAccessToken() }
                val retryRequest = chain.request().newBuilder().apply {
                    if (!newToken.isNullOrBlank()) {
                        header("Authorization", "Bearer $newToken")
                    }
                }.build()
                return chain.proceed(retryRequest)
            }
        }
        return response
    }
}
