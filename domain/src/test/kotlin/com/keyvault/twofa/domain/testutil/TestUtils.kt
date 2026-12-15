package com.keyvault.twofa.domain.testutil

import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.repository.AccountRepository
import com.keyvault.twofa.domain.result.DomainResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.jupiter.api.Assertions.fail

fun <T, E> DomainResult<T, E>.assertSuccess(): T = when (this) {
    is DomainResult.Success -> value
    is DomainResult.Failure -> fail("Expected Success but was Failure($error)")
}

fun <T, E> DomainResult<T, E>.assertFailure(): E = when (this) {
    is DomainResult.Failure -> error
    is DomainResult.Success -> fail("Expected Failure but was Success($value)")
}

fun ascii(text: String): ByteArray = text.toByteArray(Charsets.US_ASCII)

fun newAccount(
    issuer: String = "GitHub",
    accountName: String = "alice@example.com",
    secret: ByteArray = ascii("12345678901234567890"),
    params: OtpParams = OtpParams(),
) = NewAccount(issuer, accountName, Secret(secret), params)

class FakeAccountRepository(initial: List<Account> = emptyList()) : AccountRepository {
    private val state = MutableStateFlow(initial)
    private var nextId = (initial.maxOfOrNull { it.id } ?: 0L) + 1
    var addAllCalls = 0
        private set

    override fun observeAccounts(): Flow<List<Account>> = state
    override suspend fun getAll(): List<Account> = state.value

    override suspend fun add(account: NewAccount): Long {
        val id = nextId++
        state.update {
            it + Account(id, account.issuer, account.accountName, account.secret, account.params, account.createdAtMillis ?: 0L)
        }
        return id
    }

    override suspend fun addAll(accounts: List<NewAccount>) {
        addAllCalls++
        accounts.forEach { add(it) }
    }

    override suspend fun delete(id: Long) = state.update { list -> list.filterNot { it.id == id } }
}
