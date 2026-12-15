@file:OptIn(ExperimentalCoroutinesApi::class)

package com.keyvault.twofa.testutil

import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.AutoLockTimeout
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.repository.AccountRepository
import com.keyvault.twofa.domain.repository.SettingsRepository
import com.keyvault.twofa.security.SecureClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext

/** Replaces Dispatchers.Main (viewModelScope) with a test dispatcher; runTest then shares its scheduler. */
class MainDispatcherExtension(val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) :
    BeforeEachCallback, AfterEachCallback {
    override fun beforeEach(context: ExtensionContext) = Dispatchers.setMain(dispatcher)
    override fun afterEach(context: ExtensionContext) = Dispatchers.resetMain()
}

class FakeAccountRepository : AccountRepository {
    private val state = MutableStateFlow<List<Account>>(emptyList())
    private var nextId = 1L

    override fun observeAccounts(): Flow<List<Account>> = state
    override suspend fun getAll(): List<Account> = state.value

    override suspend fun add(account: NewAccount): Long {
        val id = nextId++
        // Mirror the real repository: it stores its own (encrypted) copy of the key.
        val copy = com.keyvault.twofa.domain.model.Secret(account.secret.copyBytes())
        state.update { it + Account(id, account.issuer, account.accountName, copy, account.params, 0L) }
        return id
    }

    override suspend fun addAll(accounts: List<NewAccount>) = accounts.forEach { add(it) }
    override suspend fun delete(id: Long) = state.update { list -> list.filterNot { it.id == id } }
}

class FakeSettings(initial: AutoLockTimeout = AutoLockTimeout.MINUTE_1) : SettingsRepository {
    override val autoLockTimeout = MutableStateFlow(initial)
    override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        autoLockTimeout.value = timeout
    }
}

class FakeClipboard : SecureClipboard {
    val copies = mutableListOf<Pair<String, String>>()
    override fun copySensitive(label: String, text: String) {
        copies += label to text
    }
}
