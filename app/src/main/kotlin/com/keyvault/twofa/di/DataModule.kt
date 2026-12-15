package com.keyvault.twofa.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.keyvault.twofa.data.crypto.KeystoreCryptoManager
import com.keyvault.twofa.data.crypto.SecretCipher
import com.keyvault.twofa.data.local.AccountDao
import com.keyvault.twofa.data.local.KeyVaultDatabase
import com.keyvault.twofa.data.repository.AccountRepositoryImpl
import com.keyvault.twofa.data.repository.SettingsRepositoryImpl
import com.keyvault.twofa.domain.repository.AccountRepository
import com.keyvault.twofa.domain.repository.SettingsRepository
import com.keyvault.twofa.security.SecureClipboard
import com.keyvault.twofa.security.SensitiveClipboard
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): KeyVaultDatabase =
        Room.databaseBuilder<KeyVaultDatabase>(context, KeyVaultDatabase.NAME).build()

    @Provides
    fun accountDao(database: KeyVaultDatabase): AccountDao = database.accountDao()

    @Provides
    @Singleton
    fun preferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { context.preferencesDataStoreFile("settings") })
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    abstract fun accountRepository(impl: AccountRepositoryImpl): AccountRepository

    @Binds
    abstract fun settingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    abstract fun secretCipher(impl: KeystoreCryptoManager): SecretCipher

    @Binds
    abstract fun secureClipboard(impl: SensitiveClipboard): SecureClipboard
}
