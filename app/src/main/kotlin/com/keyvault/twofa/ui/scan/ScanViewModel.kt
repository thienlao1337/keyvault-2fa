package com.keyvault.twofa.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.result.DomainResult
import com.keyvault.twofa.domain.uri.OtpAuthParseError
import com.keyvault.twofa.domain.uri.OtpAuthUriParser
import com.keyvault.twofa.domain.usecase.AddAccountUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the confirmation dialog shows. The secret itself stays inside the ViewModel. */
data class ScannedAccount(val issuer: String, val accountName: String, val params: OtpParams)

sealed interface ScanError {
    data class Invalid(val reason: OtpAuthParseError) : ScanError
    data object Duplicate : ScanError
}

data class ScanUiState(
    /** Non-null while the confirmation dialog is shown; scanning is paused. */
    val pending: ScannedAccount? = null,
    /** Banner over the viewfinder; cleared automatically. */
    val error: ScanError? = null,
    val isSaving: Boolean = false,
)

sealed interface ScanEffect {
    data class Added(val label: String) : ScanEffect
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val addAccount: AddAccountUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ScanEffect>(Channel.BUFFERED)
    val effects: Flow<ScanEffect> = _effects.receiveAsFlow()

    private var pendingAccount: NewAccount? = null
    private var clearErrorJob: Job? = null

    /** Called for every frame that contains a QR code; ignored while a result is being confirmed. */
    fun onQrCodeDetected(raw: String) {
        if (_uiState.value.pending != null || _uiState.value.isSaving) return
        when (val result = OtpAuthUriParser.parse(raw)) {
            is DomainResult.Success -> {
                clearErrorJob?.cancel()
                pendingAccount = result.value
                _uiState.value = ScanUiState(
                    pending = ScannedAccount(result.value.issuer, result.value.accountName, result.value.params),
                )
            }
            is DomainResult.Failure -> showError(ScanError.Invalid(result.error))
        }
    }

    fun onConfirm() {
        val account = pendingAccount ?: return
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            when (addAccount(account)) {
                is DomainResult.Success -> {
                    discardPending()
                    _effects.send(ScanEffect.Added(account.label))
                }
                is DomainResult.Failure -> {
                    discardPending()
                    showError(ScanError.Duplicate)
                }
            }
        }
    }

    fun onDismissConfirmation() = discardPending()

    private fun showError(error: ScanError) {
        _uiState.update { it.copy(error = error) }
        clearErrorJob?.cancel()
        clearErrorJob = viewModelScope.launch {
            delay(ERROR_VISIBLE_MILLIS)
            _uiState.update { it.copy(error = null) }
        }
    }

    /** The repository has already encrypted its own copy, so the in-memory secret can be zeroed. */
    private fun discardPending() {
        pendingAccount?.secret?.wipe()
        pendingAccount = null
        _uiState.update { it.copy(pending = null, isSaving = false) }
    }

    override fun onCleared() {
        pendingAccount?.secret?.wipe()
    }

    private companion object {
        const val ERROR_VISIBLE_MILLIS = 4_000L
    }
}
