package com.astr.uncle.core.network

import com.astr.uncle.BuildConfig
import okhttp3.CertificatePinner
import okhttp3.Interceptor
import okhttp3.Response
import timber.log.Timber
import javax.inject.Inject

/**
 * SSL Certificate Pinning via OkHttp CertificatePinner.
 *
 * PRODUCTION: Replace placeholder SHA-256 pins with real certificate hashes.
 * Run: `openssl s_client -connect api.uncle.gov.in:443 | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | base64`
 *
 * DEBUG builds skip pinning to allow proxying / development.
 */
class SslPinningInterceptor @Inject constructor() : Interceptor {

    companion object {
        /**
         * Build a [CertificatePinner] for the production API host.
         * Call this when building OkHttpClient.
         */
        fun buildPinner(): CertificatePinner? {
            if (!BuildConfig.ENABLE_SSL_PINNING) return null

            return CertificatePinner.Builder()
                // Replace these with real SHA-256 SPKI pins before release
                .add(
                    "uncle.gov.in",
                    "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", // Primary
                    "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=", // Backup
                )
                .add(
                    "*.uncle.gov.in",
                    "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                    "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=",
                )
                .build()
        }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        // Pinning is handled by CertificatePinner on OkHttpClient level.
        // This interceptor can be used for additional logging.
        return try {
            chain.proceed(chain.request())
        } catch (e: javax.net.ssl.SSLPeerUnverifiedException) {
            Timber.e(e, "SslPinningInterceptor: Certificate pin mismatch!")
            throw e
        }
    }
}
