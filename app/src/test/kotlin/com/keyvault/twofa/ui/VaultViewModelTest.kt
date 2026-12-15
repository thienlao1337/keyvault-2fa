@file:OptIn(ExperimentalCoroutinesApi::class)

package com.keyvault.twofa.ui

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.EpochClock
import com.keyvault.twofa.domain.usecase.DeleteAccountUseCase
import com.keyvault.twofa.domain.usecase.ObserveVaultCodesUseCase
import com.keyvault.twofa.security.AppLockManager
import com.keyvault.twofa.security.ElapsedClock
import com.keyvault.twofa.testutil.FakeAccountRepository
import com.keyvault.twofa.testutil.FakeClipboard
import com.keyvault.twofa.testutil.FakeSettings
import com.keyvault.twofa.testutil.MainDispatcherExtension
import com.keyvault.twofa.ui.vault.VaultAction
import com.keyvault.twofa.ui.vault.VaultEffect
import com.keyvault.twofa.ui.vault.VaultUiState
import com.keyvault.twofa.ui.vault.VaultViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class VaultViewModelTest {
    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension()

    private val rfcSecret = "12345678901234567890".toByteArray()
    private val repo = FakeAccountRepository()
    private val clipboard = FakeClipboard()
    private val savedState = SavedStateHandle()

    private class Fixture(val vm: VaultViewModel, val lock: AppLockManager)

    /** Wall clock = RFC 6238 time 1111111109 s + virtual time, so codes are known test vectors. */
    private fun TestScope.fixture(): Fixture {
        val lock = AppLockManager(FakeSettings(), ElapsedClock { testScheduler.currentTime }, backgroundScope)
        lock.unlock()
        val clock = EpochClock { 1_111_111_109_000 + testScheduler.currentTime }
        val vm = VaultViewModel(
            ObserveVaultCodesUseCase(repo, clock, main.dispatcher),
            DeleteAccountUseCase(repo),
            lock,
            clipboard,
            savedState,
        )
        return Fixture(vm, lock)
    }

    private suspend fun add(issuer: String, name: String) =
        repo.add(NewAccount(issuer, name, Secret(rfcSecret), OtpParams(digits = 8)))

    @Test
    fun `shows live codes with countdown and expiry flag`() = runTest {
        add("GitHub", "alice")
        val f = fixture()
        f.vm.uiState.test {
            val first = awaitMatching { !it.isLoading }.accounts.single()
            assertEquals("07081804", first.code)
            assertEquals(1_000, first.remainingMillis)
            assertTrue(first.isExpiring)
            val next = awaitItem().accounts.single()
            assertEquals("14050471", next.code)
            assertEquals(30_000, next.remainingMillis)
            assertEquals(false, next.isExpiring)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `search filters by issuer or account name, case-insensitively`() = runTest {
        add("GitHub", "alice")
        add("Google", "bob@gmail.com")
        add("AWS", "root")
        val f = fixture()
        f.vm.uiState.test {
            f.vm.onAction(VaultAction.QueryChanged("  GIT "))
            assertEquals(listOf("GitHub"), awaitMatching { !it.isLoading && it.query == "  GIT " }.accounts.map { it.issuer })
            f.vm.onAction(VaultAction.QueryChanged("gmail"))
            val byName = awaitMatching { it.query == "gmail" }
            assertEquals(listOf("Google"), byName.accounts.map { it.issuer })
            assertEquals(3, byName.totalCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `tap copies the raw code as sensitive and reports it`() = runTest {
        add("GitHub", "alice")
        val f = fixture()
        f.vm.uiState.test {
            val id = awaitMatching { it.accounts.isNotEmpty() }.accounts.single().id
            f.vm.effects.test {
                f.vm.onAction(VaultAction.Copy(id))
                assertEquals(VaultEffect.CodeCopied("GitHub (alice)"), awaitItem())
            }
            assertEquals(listOf("GitHub (alice)" to "07081804"), clipboard.copies)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `delete needs confirmation`() = runTest {
        val id = add("GitHub", "alice")
        val f = fixture()
        f.vm.uiState.test {
            awaitMatching { it.accounts.isNotEmpty() }
            f.vm.onAction(VaultAction.RequestDelete(id))
            assertEquals(id, awaitMatching { it.pendingDelete != null }.pendingDelete?.id)

            f.vm.onAction(VaultAction.DismissDelete)
            val dismissed = awaitMatching { it.pendingDelete == null }
            assertEquals(1, dismissed.totalCount)

            f.vm.onAction(VaultAction.RequestDelete(id))
            awaitMatching { it.pendingDelete != null }
            f.vm.effects.test {
                f.vm.onAction(VaultAction.ConfirmDelete)
                assertEquals(VaultEffect.AccountDeleted("GitHub (alice)"), awaitItem())
            }
            assertEquals(0, awaitMatching { it.totalCount == 0 }.accounts.size)
            cancelAndIgnoreRemainingEvents()
        }
        assertTrue(repo.getAll().isEmpty())
    }

    @Test
    fun `locking drops decrypted codes from the state`() = runTest {
        add("GitHub", "alice")
        val f = fixture()
        f.vm.uiState.test {
            awaitMatching { it.accounts.isNotEmpty() }
            f.lock.lock()
            val locked = awaitMatching { it.isLoading }
            assertTrue(locked.accounts.isEmpty())
            assertNull(locked.pendingDelete)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `label handed back by an add flow becomes a one-off effect`() = runTest {
        val f = fixture()
        f.vm.effects.test {
            savedState[VaultViewModel.KEY_ADDED_LABEL] = "AWS (root)"
            assertEquals(VaultEffect.AccountAdded("AWS (root)"), awaitItem())
        }
        assertNull(savedState.get<String>(VaultViewModel.KEY_ADDED_LABEL))
    }

    private suspend fun app.cash.turbine.ReceiveTurbine<VaultUiState>.awaitMatching(
        predicate: (VaultUiState) -> Boolean,
    ): VaultUiState {
        while (true) {
            val item = awaitItem()
            if (predicate(item)) return item
        }
    }
}
