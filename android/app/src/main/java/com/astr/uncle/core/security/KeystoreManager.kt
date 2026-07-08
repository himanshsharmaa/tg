package com.astr.uncle.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages cryptographic keys stored in the Android Keystore.
 * Keys are hardware-backed when available (StrongBox / TEE).
 */
@Singleton
class KeystoreManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val DB_KEY_ALIAS = "uncle_db_key"
        private const val PREFS_KEY_ALIAS = "uncle_prefs_key"
    }

    private val keyStore: KeyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply {
        load(null)
    }

    /**
     * Returns or creates the AES-256-GCM key used for encrypting the Room database.
     */
    fun getDatabaseKey(): SecretKey {
        return getOrCreateKey(DB_KEY_ALIAS)
    }

    /**
     * Returns or creates the AES-256-GCM key used for DataStore encryption.
     */
    fun getPreferencesKey(): SecretKey {
        return getOrCreateKey(PREFS_KEY_ALIAS)
    }

    private fun getOrCreateKey(alias: String): SecretKey {
        // Return existing key if present
        if (keyStore.containsAlias(alias)) {
            val entry = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return entry.secretKey
        }

        // Generate new hardware-backed key
        Timber.i("KeystoreManager: Generating new key for alias '$alias'")
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER,
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false) // No biometric required for background ops
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun deleteKey(alias: String) {
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
            Timber.i("KeystoreManager: Deleted key '$alias'")
        }
    }
}
