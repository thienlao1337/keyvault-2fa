package com.keyvault.twofa.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import app.cash.turbine.test
import com.keyvault.twofa.data.repository.SettingsRepositoryImpl
import com.keyvault.twofa.domain.model.AutoLockTimeout
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SettingsRepositoryImplTest {
    @TempDir
    lateinit var dir: File

    private fun TestScope.dataStore() = PreferenceDataStoreFactory.create(
        scope = backgroundScope,
        produceFile = { File(dir, "settings.preferences_pb") },
    )

    @Test
    fun `default timeout until one is saved, then the saved value`() = runTest {
        val repo = SettingsRepositoryImpl(dataStore())
        repo.autoLockTimeout.test {
            assertEquals(AutoLockTimeout.DEFAULT, awaitItem())
            repo.setAutoLockTimeout(AutoLockTimeout.IMMEDIATELY)
            assertEquals(AutoLockTimeout.IMMEDIATELY, awaitItem())
        }
    }

    @Test
    fun `unknown stored value falls back to the default`() = runTest {
        val store = dataStore()
        store.edit { it[SettingsRepositoryImpl.AUTO_LOCK_TIMEOUT] = "FOREVER" }
        SettingsRepositoryImpl(store).autoLockTimeout.test {
            assertEquals(AutoLockTimeout.DEFAULT, awaitItem())
        }
    }
}
