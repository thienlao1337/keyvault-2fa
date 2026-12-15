@file:OptIn(ExperimentalCoroutinesApi::class)

package com.keyvault.twofa.ui

import app.cash.turbine.test
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.uri.OtpAuthParseError
import com.keyvault.twofa.domain.usecase.AddAccountUseCase
import com.keyvault.twofa.testutil.FakeAccountRepository
import com.keyvault.twofa.testutil.MainDispatcherExtension
import com.keyvault.twofa.ui.scan.ScanEffect
import com.keyvault.twofa.ui.scan.ScanError
import com.keyvault.twofa.ui.scan.ScanViewModel
import com.keyvault.twofa.ui.scan.ScannedAccount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ScanViewModelTest {
    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension()

    private val repo = FakeAccountRepository()
    private val vm = ScanViewModel(AddAccountUseCase(repo))
    private val uri = "otpauth://totp/ACME:alice?secret=JBSWY3DPEHPK3PXP&issuer=ACME&digits=8&algorithm=SHA256"

    @Test
    fun `valid QR pauses scanning and asks for confirmation without exposing the secret`() = runTest {
        vm.onQrCodeDetected(uri)
        val pending = vm.uiState.value.pending
        assertEquals(ScannedAccount("ACME", "alice", OtpParams(OtpAlgorithm.SHA256, 8, 30)), pending)

        vm.onQrCodeDetected("otpauth://totp/Other:bob?secret=JBSWY3DPEHPK3PXP") // ignored while confirming
        assertEquals(pending, vm.uiState.value.pending)
    }

    @Test
    fun `confirm saves and reports the label`() = runTest {
        vm.onQrCodeDetected(uri)
        vm.effects.test {
            vm.onConfirm()
            assertEquals(ScanEffect.Added("ACME (alice)"), awaitItem())
        }
        assertEquals(1, repo.getAll().size)
        assertNull(vm.uiState.value.pending)
    }

    @Test
    fun `invalid QR shows a temporary error and keeps scanning`() = runTest {
        vm.onQrCodeDetected("https://example.com")
        assertEquals(ScanError.Invalid(OtpAuthParseError.NotOtpAuthUri), vm.uiState.value.error)
        assertNull(vm.uiState.value.pending)
        advanceTimeBy(4_001)
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `duplicate is reported and nothing is saved twice`() = runTest {
        vm.onQrCodeDetected(uri)
        vm.onConfirm()
        vm.onQrCodeDetected(uri)
        vm.onConfirm()
        assertEquals(ScanError.Duplicate, vm.uiState.value.error)
        assertEquals(1, repo.getAll().size)
    }

    @Test
    fun `cancel discards the scanned account`() = runTest {
        vm.onQrCodeDetected(uri)
        vm.onDismissConfirmation()
        assertNull(vm.uiState.value.pending)
        vm.onConfirm() // nothing pending any more
        assertEquals(0, repo.getAll().size)
    }
}
