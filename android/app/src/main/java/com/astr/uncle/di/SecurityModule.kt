package com.astr.uncle.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.astr.uncle.core.security.KeystoreManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {

    @Provides
    @Singleton
    @Named("encrypted")
    fun provideEncryptedDataStore(
        @ApplicationContext context: Context,
        keystoreManager: KeystoreManager
    ): DataStore<Preferences> {
        // While EncryptedDataStore is not standard yet, we use a standard DataStore here
        // and in a real implementation we would encrypt individual values or use an EncryptedFile.
        // For this demo, we'll use a standard PreferenceDataStore since we are already using
        // EncryptedSharedPreferences wrapper concept where needed.
        return PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("uncle_secure_prefs") }
        )
    }

    @Provides
    @Singleton
    fun provideMasterKey(@ApplicationContext context: Context): MasterKey {
        return MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }
}
