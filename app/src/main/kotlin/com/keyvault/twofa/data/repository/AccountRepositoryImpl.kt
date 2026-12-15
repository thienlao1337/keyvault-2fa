package com.keyvault.twofa.data.repository

import android.util.Log
import com.keyvault.twofa.data.crypto.SecretCipher
import com.keyvault.twofa.data.local.AccountDao
import com.keyvault.twofa.data.local.AccountEntity
import com.keyvault.twofa.data.mapper.toDomain
import com.keyvault.twofa.data.mapper.toEntity
import com.keyvault.twofa.di.DefaultDispatcher
import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.repository.AccountRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

/** Encrypts on write and decrypts on read; all crypto runs on [dispatcher], never on the main thread. */
@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val dao: AccountDao,
    private val cipher: SecretCipher,
    private val clock: EpochClock,
    @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) : AccountRepository {

    override fun observeAccounts(): Flow<List<Account>> =
        dao.observeAll().map { it.decryptAll() }.flowOn(dispatcher)

    override suspend fun getAll(): List<Account> = withContext(dispatcher) { dao.getAll().decryptAll() }

    override suspend fun add(account: NewAccount): Long = withContext(dispatcher) {
        dao.insert(account.toEntity(cipher, clock.nowMillis()))
    }

    override suspend fun addAll(accounts: List<NewAccount>) = withContext(dispatcher) {
        val now = clock.nowMillis()
        dao.insertAll(accounts.map { it.toEntity(cipher, now) })
    }

    override suspend fun delete(id: Long) = withContext(dispatcher) { dao.deleteById(id) }

    /**
     * A record that cannot be decrypted (e.g. the Keystore key was wiped) is skipped instead of
     * breaking the whole vault. Only the row id is logged, never labels or key material.
     */
    private fun List<AccountEntity>.decryptAll(): List<Account> = mapNotNull { entity ->
        try {
            entity.toDomain(cipher)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "Cannot decrypt account id=${entity.id}: ${e.javaClass.simpleName}")
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Corrupt account id=${entity.id}: ${e.javaClass.simpleName}")
            null
        }
    }

    private companion object {
        const val TAG = "AccountRepository"
    }
}
