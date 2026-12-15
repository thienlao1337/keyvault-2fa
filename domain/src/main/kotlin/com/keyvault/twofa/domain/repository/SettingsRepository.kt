package com.keyvault.twofa.domain.repository

import com.keyvault.twofa.domain.model.AutoLockTimeout
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val autoLockTimeout: Flow<AutoLockTimeout>
    suspend fun setAutoLockTimeout(timeout: AutoLockTimeout)
}
