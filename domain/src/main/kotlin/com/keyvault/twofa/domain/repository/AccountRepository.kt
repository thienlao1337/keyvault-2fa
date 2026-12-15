package com.keyvault.twofa.domain.repository

import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.NewAccount
import kotlinx.coroutines.flow.Flow

/** Source of decrypted accounts. Implementations encrypt at rest and decrypt off the main thread. */
interface AccountRepository {
    fun observeAccounts(): Flow<List<Account>>
    suspend fun getAll(): List<Account>
    suspend fun add(account: NewAccount): Long
    suspend fun addAll(accounts: List<NewAccount>)
    suspend fun delete(id: Long)
}
