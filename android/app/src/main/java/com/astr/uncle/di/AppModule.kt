package com.astr.uncle.di

import android.content.Context
import com.astr.uncle.core.database.AppDatabase
import com.astr.uncle.core.database.BufferedFrameDao
import com.astr.uncle.core.database.EvidenceDao
import com.astr.uncle.core.database.LogEntryDao
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.util.Base64
import java.security.SecureRandom
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
        masterKey: MasterKey
    ): AppDatabase {
        val sharedPrefs = EncryptedSharedPreferences.create(
            context,
            "db_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        
        var dbKeyBase64 = sharedPrefs.getString("db_key", null)
        if (dbKeyBase64 == null) {
            val secureRandom = SecureRandom()
            val bytes = ByteArray(32)
            secureRandom.nextBytes(bytes)
            dbKeyBase64 = Base64.encodeToString(bytes, Base64.DEFAULT)
            sharedPrefs.edit().putString("db_key", dbKeyBase64).apply()
        }
        
        val keyBytes = Base64.decode(dbKeyBase64, Base64.DEFAULT)
        return AppDatabase.create(context, keyBytes)
    }

    @Provides
    fun provideBufferedFrameDao(database: AppDatabase): BufferedFrameDao = database.bufferedFrameDao()

    @Provides
    fun provideEvidenceDao(database: AppDatabase): EvidenceDao = database.evidenceDao()

    @Provides
    fun provideLogEntryDao(database: AppDatabase): LogEntryDao = database.logEntryDao()
}
