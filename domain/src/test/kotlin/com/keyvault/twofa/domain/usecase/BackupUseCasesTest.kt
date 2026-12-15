package com.keyvault.twofa.domain.usecase

import com.keyvault.twofa.domain.backup.BackupCodec
import com.keyvault.twofa.domain.backup.BackupCrypto
import com.keyvault.twofa.domain.backup.BackupError
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.testutil.FakeAccountRepository
import com.keyvault.twofa.domain.testutil.ascii
import com.keyvault.twofa.domain.testutil.assertFailure
import com.keyvault.twofa.domain.testutil.assertSuccess
import com.keyvault.twofa.domain.testutil.newAccount
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BackupUseCasesTest {
    private val codec = BackupCodec(BackupCrypto(iterations = 100_000))
    private val password = "s3cure-backup-pw".toCharArray()
    private val clock = EpochClock { 1_765_000_000_000 }

    @Test
    fun `export of an empty vault is refused`() = runTest {
        val export = ExportBackupUseCase(FakeAccountRepository(), codec, clock, StandardTestDispatcher(testScheduler))
        assertEquals(BackupError.EmptyVault, export(password).assertFailure())
    }

    @Test
    fun `export then import into an empty vault restores all accounts`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val source = FakeAccountRepository()
        source.add(newAccount("GitHub", "alice"))
        source.add(newAccount("Google", "alice@gmail.com", secret = ascii("abcdefghijklmnopqrst")))

        val exported = ExportBackupUseCase(source, codec, clock, dispatcher)(password).assertSuccess()
        assertEquals(2, exported.accountCount)

        val target = FakeAccountRepository()
        val result = ImportBackupUseCase(target, codec, dispatcher)(exported.content, password).assertSuccess()
        assertEquals(ImportResult(imported = 2, skippedDuplicates = 0), result)
        assertEquals(listOf("GitHub", "Google"), target.getAll().map { it.issuer })
        assertEquals(source.getAll().map { it.secret }, target.getAll().map { it.secret })
    }

    @Test
    fun `import skips accounts already in the vault and duplicates inside the file`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val source = FakeAccountRepository()
        source.add(newAccount("GitHub", "alice"))
        source.add(newAccount("github ", " ALICE")) // same secret, label differs only by case/space
        source.add(newAccount("GitHub", "alice", secret = ascii("different-secret-123"))) // re-enrolment
        source.add(newAccount("AWS", "root"))
        val content = ExportBackupUseCase(source, codec, clock, dispatcher)(password).assertSuccess().content

        val target = FakeAccountRepository()
        target.add(newAccount("AWS", "root"))

        val result = ImportBackupUseCase(target, codec, dispatcher)(content, password).assertSuccess()

        assertEquals(ImportResult(imported = 2, skippedDuplicates = 2), result)
        assertEquals(3, target.getAll().size)
    }

    @Test
    fun `re-importing the same file imports nothing and does not write`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = FakeAccountRepository()
        repo.add(newAccount())
        val content = ExportBackupUseCase(repo, codec, clock, dispatcher)(password).assertSuccess().content

        val result = ImportBackupUseCase(repo, codec, dispatcher)(content, password).assertSuccess()

        assertEquals(ImportResult(imported = 0, skippedDuplicates = 1), result)
        assertEquals(0, repo.addAllCalls)
    }

    @Test
    fun `wrong password leaves the vault untouched`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val source = FakeAccountRepository().apply { add(newAccount()) }
        val content = ExportBackupUseCase(source, codec, clock, dispatcher)(password).assertSuccess().content
        val target = FakeAccountRepository()

        val error = ImportBackupUseCase(target, codec, dispatcher)(content, "wrong-password".toCharArray()).assertFailure()

        assertEquals(BackupError.WrongPasswordOrCorrupted, error)
        assertEquals(0, target.getAll().size)
    }
}
