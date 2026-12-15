@file:OptIn(ExperimentalCoroutinesApi::class)

package com.keyvault.twofa.domain.usecase

import app.cash.turbine.test
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.testutil.FakeAccountRepository
import com.keyvault.twofa.domain.testutil.ascii
import com.keyvault.twofa.domain.testutil.assertFailure
import com.keyvault.twofa.domain.testutil.assertSuccess
import com.keyvault.twofa.domain.testutil.newAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AccountUseCasesTest {

    /** Wall clock driven by the test scheduler's virtual time, starting at [startMillis]. */
    private fun TestScope.virtualClock(startMillis: Long) = EpochClock { startMillis + testScheduler.currentTime }

    @Test
    fun `live codes follow RFC 6238 vectors and roll over at the period boundary`() = runTest {
        val repo = FakeAccountRepository()
        repo.add(newAccount(params = OtpParams(digits = 8)))
        // 1111111109 s: last second of time step 0x23523EC.
        val useCase = ObserveVaultCodesUseCase(repo, virtualClock(1_111_111_109_000), StandardTestDispatcher(testScheduler))

        useCase().test {
            val first = awaitItem().single().code
            assertEquals("07081804", first.value)
            assertEquals(1_000, first.remainingMillis)

            val second = awaitItem().single().code // one second later, new time step
            assertEquals("14050471", second.value) // same step as RFC vector 1111111111
            assertEquals(30_000, second.remainingMillis)
            assertEquals(first.counter + 1, second.counter)

            val third = awaitItem().single().code
            assertEquals("14050471", third.value)
            assertEquals(29_000, third.remainingMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `ticks align to whole seconds of the system clock`() = runTest {
        val repo = FakeAccountRepository().apply { add(newAccount()) }
        // 1_000_000_750 mod 30_000 = 10_750 → 19_250 ms left in the step
        val useCase = ObserveVaultCodesUseCase(repo, virtualClock(1_000_000_750), StandardTestDispatcher(testScheduler))

        useCase().test {
            assertEquals(19_250, awaitItem().single().code.remainingMillis)
            assertEquals(19_000, awaitItem().single().code.remainingMillis) // next tick after 250 ms, not 1000 ms
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `list updates when an account is deleted`() = runTest {
        val repo = FakeAccountRepository()
        val keep = repo.add(newAccount("A", "a"))
        val drop = repo.add(newAccount("B", "b", secret = ascii("another-secret-12345")))
        val useCase = ObserveVaultCodesUseCase(repo, virtualClock(0), StandardTestDispatcher(testScheduler))

        useCase().test {
            assertEquals(listOf(keep, drop), awaitItem().map { it.accountId })
            DeleteAccountUseCase(repo)(drop)
            assertEquals(listOf(keep), awaitItem().map { it.accountId })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `codes never expose the secret`() = runTest {
        val repo = FakeAccountRepository().apply { add(newAccount()) }
        ObserveVaultCodesUseCase(repo, virtualClock(0), StandardTestDispatcher(testScheduler))().test {
            val text = awaitItem().toString()
            assertTrue("12345678901234567890" !in text)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `adding a duplicate is refused, a re-enrolment is allowed`() = runTest {
        val repo = FakeAccountRepository()
        val add = AddAccountUseCase(repo)

        add(newAccount("GitHub", "alice")).assertSuccess()
        assertEquals(AddAccountError.Duplicate, add(newAccount(" github", "Alice ")).assertFailure())
        add(newAccount("GitHub", "alice", secret = ascii("new-secret-after-reset"))).assertSuccess()
        assertEquals(2, repo.getAll().size)
    }
}
