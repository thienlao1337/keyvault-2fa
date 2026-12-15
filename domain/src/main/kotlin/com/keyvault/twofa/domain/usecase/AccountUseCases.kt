package com.keyvault.twofa.domain.usecase

import com.keyvault.twofa.domain.model.AccountCode
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.otp.Totp
import com.keyvault.twofa.domain.otp.secondTicks
import com.keyvault.twofa.domain.repository.AccountRepository
import com.keyvault.twofa.domain.result.DomainResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** Live codes for every account, re-emitted at each whole second of the system clock. */
class ObserveVaultCodesUseCase(
    private val repository: AccountRepository,
    private val clock: EpochClock,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    operator fun invoke(): Flow<List<AccountCode>> =
        combine(repository.observeAccounts(), clock.secondTicks()) { accounts, now ->
            accounts.map { account ->
                AccountCode(
                    accountId = account.id,
                    issuer = account.issuer,
                    accountName = account.accountName,
                    code = Totp.generate(account.secret, account.params, now),
                )
            }
        }
            .distinctUntilChanged()
            .flowOn(dispatcher)
}

sealed interface AddAccountError {
    data object Duplicate : AddAccountError
}

class AddAccountUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(account: NewAccount): DomainResult<Long, AddAccountError> {
        if (repository.getAll().any { it.isDuplicateOf(account) }) {
            return DomainResult.Failure(AddAccountError.Duplicate)
        }
        return DomainResult.Success(repository.add(account))
    }
}

class DeleteAccountUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(id: Long) = repository.delete(id)
}
