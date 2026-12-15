package com.keyvault.twofa.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.keyvault.twofa.domain.model.AutoLockTimeout
import com.keyvault.twofa.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val autoLockTimeout: Flow<AutoLockTimeout> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> AutoLockTimeout.fromNameOrDefault(prefs[AUTO_LOCK_TIMEOUT]) }
        .distinctUntilChanged()

    override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        dataStore.edit { it[AUTO_LOCK_TIMEOUT] = timeout.name }
    }

    internal companion object {
        val AUTO_LOCK_TIMEOUT = stringPreferencesKey("auto_lock_timeout")
    }
}
