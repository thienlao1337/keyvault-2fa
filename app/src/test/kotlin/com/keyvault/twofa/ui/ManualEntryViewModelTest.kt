package com.keyvault.twofa.ui

import app.cash.turbine.test
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.otp.Base32Error
import com.keyvault.twofa.domain.usecase.AddAccountUseCase
import com.keyvault.twofa.domain.validation.AccountField
import com.keyvault.twofa.domain.validation.FieldError
import com.keyvault.twofa.testutil.FakeAccountRepository
import com.keyvault.twofa.testutil.MainDispatcherExtension
import com.keyvault.twofa.ui.manual.ManualEntryAction
import com.keyvault.twofa.ui.manual.ManualEntryEffect
import com.keyvault.twofa.ui.manual.ManualEntryViewModel
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ManualEntryViewModelTest {
    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension()

    private val repo = FakeAccountRepository()
    private val vm = ManualEntryViewModel(AddAccountUseCase(repo))
    private val state get() = vm.uiState.value

    private fun fillValid() {
        vm.onAction(ManualEntryAction.IssuerChanged("GitHub"))
        vm.onAction(ManualEntryAction.AccountNameChanged("alice"))
        vm.onAction(ManualEntryAction.SecretChanged("jbsw y3dp ehpk 3pxp"))
    }

    @Test
    fun `fresh form shows no errors but cannot be saved`() {
        assertFalse(state.canSave)
        AccountField.entries.forEach { assertNull(state.visibleError(it)) }
    }

    @Test
    fun `errors appear in real time only for edited fields`() {
        vm.onAction(ManualEntryAction.SecretChanged("JBSW1"))
        assertEquals(FieldError.InvalidSecret(Base32Error.InvalidChar('1', 4)), state.visibleError(AccountField.SECRET))
        assertNull(state.visibleError(AccountField.ACCOUNT_NAME)) // invalid but untouched

        vm.onAction(ManualEntryAction.SecretChanged("JBSWY3DPEHPK3PXP"))
        assertNull(state.visibleError(AccountField.SECRET))
    }

    @Test
    fun `period keeps digits only and is range-checked`() {
        vm.onAction(ManualEntryAction.PeriodChanged("6a0"))
        assertEquals("60", state.draft.period)
        vm.onAction(ManualEntryAction.PeriodChanged("5"))
        assertEquals(FieldError.OutOfRange(OtpParams.PERIOD_RANGE), state.visibleError(AccountField.PERIOD))
    }

    @Test
    fun `save on an invalid form reveals every error and stores nothing`() = runTest {
        vm.onAction(ManualEntryAction.Save)
        assertEquals(FieldError.Required, state.visibleError(AccountField.ACCOUNT_NAME))
        assertEquals(FieldError.Required, state.visibleError(AccountField.SECRET))
        assertTrue(repo.getAll().isEmpty())
    }

    @Test
    fun `valid form saves with the chosen parameters`() = runTest {
        fillValid()
        vm.onAction(ManualEntryAction.AlgorithmChanged(OtpAlgorithm.SHA512))
        vm.onAction(ManualEntryAction.DigitsChanged(8))
        vm.onAction(ManualEntryAction.PeriodChanged("60"))
        assertTrue(state.canSave)

        vm.effects.test {
            vm.onAction(ManualEntryAction.Save)
            assertEquals(ManualEntryEffect.Added("GitHub (alice)"), awaitItem())
        }
        val saved = repo.getAll().single()
        assertEquals(OtpParams(OtpAlgorithm.SHA512, 8, 60), saved.params)
        assertEquals(10, saved.secret.size)
    }

    @Test
    fun `duplicate is flagged and cleared on the next edit`() = runTest {
        fillValid()
        vm.onAction(ManualEntryAction.Save)
        val second = ManualEntryViewModel(AddAccountUseCase(repo))
        second.onAction(ManualEntryAction.IssuerChanged("github"))
        second.onAction(ManualEntryAction.AccountNameChanged("ALICE"))
        second.onAction(ManualEntryAction.SecretChanged("JBSWY3DPEHPK3PXP"))
        second.onAction(ManualEntryAction.Save)
        assertTrue(second.uiState.value.isDuplicate)
        assertFalse(second.uiState.value.isSaving)

        second.onAction(ManualEntryAction.IssuerChanged("GitHub Enterprise"))
        assertFalse(second.uiState.value.isDuplicate)
        assertEquals(1, repo.getAll().size)
    }

    @Test
    fun `state toString never contains the secret`() {
        fillValid()
        assertFalse("JBSW" in state.toString().uppercase())
    }
}
