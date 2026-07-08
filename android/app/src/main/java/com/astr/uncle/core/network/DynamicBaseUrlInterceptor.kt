package com.astr.uncle.core.network

import com.astr.uncle.data.local.datastore.AppDataStore
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Interceptor that rewrites request base URL at runtime.
 * If a custom server URL is set in AppDataStore, it rewrites host, scheme, and port.
 */
@Singleton
class DynamicBaseUrlInterceptor @Inject constructor(
    private val appDataStore: AppDataStore
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val customUrlString = runBlocking { appDataStore.serverUrlFlow.firstOrNull() }

        if (!customUrlString.isNullOrBlank()) {
            try {
                val customUrl = customUrlString.toHttpUrlOrNull()
                if (customUrl != null) {
                    val newUrl = request.url.newBuilder()
                        .scheme(customUrl.scheme)
                        .host(customUrl.host)
                        .port(customUrl.port)
                        .build()
                    request = request.newBuilder().url(newUrl).build()
                    Timber.d("DynamicBaseUrlInterceptor: Rewrote request URL to: %s", newUrl)
                }
            } catch (e: Exception) {
                Timber.e(e, "DynamicBaseUrlInterceptor: Failed to parse custom server URL: %s", customUrlString)
            }
        }
        return chain.proceed(request)
    }
}
