package com.keyvault.twofa.ui.manual

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.result.DomainResult
import com.keyvault.twofa.domain.usecase.AddAccountUseCase
import com.keyvault.twofa.domain.validation.AccountDraft
import com.keyvault.twofa.domain.validation.AccountField
import com.keyvault.twofa.domain.validation.AccountValidator
import com.keyvault.twofa.domain.validation.FieldError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ManualEntryUiState(
    val draft: AccountDraft = AccountDraft(),
    /** Errors for the current draft, recomputed on every change (real-time validation). */
    val errors: Map<AccountField, FieldError> = validationErrors(AccountDraft()),
    /** Fields the user has edited; errors are only shown for these (or for all after a Save attempt). */
    val touched: Set<AccountField> = emptySet(),
    val showSecret: Boolean = false,
    val isSaving: Boolean = false,
    val isDuplicate: Boolean = false,
) {
    val canSave: Boolean get() = errors.isEmpty() && !isSaving

    fun visibleError(field: AccountField): FieldError? = errors[field]?.takeIf { field in touched }

    override fun toString(): String = "ManualEntryUiState(draft=$draft, errors=${errors.keys}, isSaving=$isSaving)"
}

sealed interface ManualEntryAction {
    data class IssuerChanged(val value: String) : ManualEntryAction
    data class AccountNameChanged(val value: String) : ManualEntryAction
    data class SecretChanged(val value: String) : ManualEntryAction
    data class AlgorithmChanged(val value: OtpAlgorithm) : ManualEntryAction
    data class DigitsChanged(val value: Int) : ManualEntryAction
    data class PeriodChanged(val value: String) : ManualEntryAction
    data object ToggleSecretVisibility : ManualEntryAction
    data object Save : ManualEntryAction
}

sealed interface ManualEntryEffect {
    data class Added(val label: String) : ManualEntryEffect
}

@HiltViewModel
class ManualEntryViewModel @Inject constructor(
    private val addAccount: AddAccountUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ManualEntryUiState())
    val uiState: StateFlow<ManualEntryUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ManualEntryEffect>(Channel.BUFFERED)
    val effects: Flow<ManualEntryEffect> = _effects.receiveAsFlow()

    fun onAction(action: ManualEntryAction) {
        when (action) {
            is ManualEntryAction.IssuerChanged -> edit(AccountField.ISSUER) { copy(issuer = action.value) }
            is ManualEntryAction.AccountNameChanged -> edit(AccountField.ACCOUNT_NAME) { copy(accountName = action.value) }
            is ManualEntryAction.SecretChanged -> edit(AccountField.SECRET) { copy(secret = action.value) }
            is ManualEntryAction.AlgorithmChanged -> edit(null) { copy(algorithm = action.value) }
            is ManualEntryAction.DigitsChanged -> edit(AccountField.DIGITS) { copy(digits = action.value) }
            is ManualEntryAction.PeriodChanged -> edit(AccountField.PERIOD) { copy(period = action.value.filter(Char::isDigit).take(3)) }
            ManualEntryAction.ToggleSecretVisibility -> _uiState.update { it.copy(showSecret = !it.showSecret) }
            ManualEntryAction.Save -> save()
        }
    }

    private fun edit(field: AccountField?, change: AccountDraft.() -> AccountDraft) {
        _uiState.update { state ->
            val draft = state.draft.change()
            state.copy(
                draft = draft,
                errors = validationErrors(draft),
                touched = if (field != null) state.touched + field else state.touched,
                isDuplicate = false,
            )
        }
    }

    private fun save() {
        val state = _uiState.value
        if (state.isSaving) return
        val account = when (val result = AccountValidator.validate(state.draft)) {
            is DomainResult.Failure -> {
                _uiState.update { it.copy(errors = result.error, touched = AccountField.entries.toSet()) }
                return
            }
            is DomainResult.Success -> result.value
        }
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            when (addAccount(account)) {
                is DomainResult.Success -> _effects.send(ManualEntryEffect.Added(account.label))
                is DomainResult.Failure -> _uiState.update { it.copy(isSaving = false, isDuplicate = true) }
            }
            account.secret.wipe()
        }
    }
}

/** Validation creates a Secret on success; it is only needed on Save, so zero it right away. */
private fun validationErrors(draft: AccountDraft): Map<AccountField, FieldError> =
    when (val result = AccountValidator.validate(draft)) {
        is DomainResult.Success -> {
            result.value.secret.wipe()
            emptyMap()
        }
        is DomainResult.Failure -> result.error
    }
