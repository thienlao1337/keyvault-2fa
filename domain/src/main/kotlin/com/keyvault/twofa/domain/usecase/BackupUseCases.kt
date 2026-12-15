package com.keyvault.twofa.domain.usecase

import com.keyvault.twofa.domain.backup.BackupCodec
import com.keyvault.twofa.domain.backup.BackupError
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.repository.AccountRepository
import com.keyvault.twofa.domain.result.DomainResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExportedBackup(val content: String, val accountCount: Int)

data class ImportResult(val imported: Int, val skippedDuplicates: Int)

/** Builds the encrypted `.kv2fa` content. PBKDF2 is CPU-bound, so it runs on [dispatcher]. */
class ExportBackupUseCase(
    private val repository: AccountRepository,
    private val codec: BackupCodec,
    private val clock: EpochClock,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /** The caller owns [password] and should wipe it afterwards. */
    suspend operator fun invoke(password: CharArray): DomainResult<ExportedBackup, BackupError> =
        withContext(dispatcher) {
            val accounts = repository.getAll()
            if (accounts.isEmpty()) {
                DomainResult.Failure(BackupError.EmptyVault)
            } else {
                DomainResult.Success(ExportedBackup(codec.encode(accounts, password, clock.nowMillis()), accounts.size))
            }
        }
}

/** Decrypts a backup and inserts only accounts that are not already in the vault (or repeated in the file). */
class ImportBackupUseCase(
    private val repository: AccountRepository,
    private val codec: BackupCodec,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /** The caller owns [password] and should wipe it afterwards. */
    suspend operator fun invoke(content: String, password: CharArray): DomainResult<ImportResult, BackupError> =
        withContext(dispatcher) {
            when (val decoded = codec.decode(content, password)) {
                is DomainResult.Failure -> decoded
                is DomainResult.Success -> {
                    val existing = repository.getAll()
                    val toInsert = mutableListOf<NewAccount>()
                    var skipped = 0
                    for (candidate in decoded.value) {
                        val duplicate = existing.any { it.isDuplicateOf(candidate) } ||
                            toInsert.any { it.isDuplicateOf(candidate) }
                        if (duplicate) skipped++ else toInsert += candidate
                    }
                    if (toInsert.isNotEmpty()) repository.addAll(toInsert)
                    DomainResult.Success(ImportResult(imported = toInsert.size, skippedDuplicates = skipped))
                }
            }
        }
}
