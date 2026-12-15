package com.keyvault.twofa.ui.vault

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keyvault.twofa.domain.model.AccountCode
import com.keyvault.twofa.domain.usecase.DeleteAccountUseCase
import com.keyvault.twofa.domain.usecase.ObserveVaultCodesUseCase
import com.keyvault.twofa.security.AppLockManager
import com.keyvault.twofa.security.AppLockState
import com.keyvault.twofa.security.SecureClipboard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class AccountCodeUi(
    val id: Long,
    val issuer: String,
    val accountName: String,
    val label: String,
    /** Raw digits, as copied to the clipboard. */
    val code: String,
    val periodMillis: Long,
    val remainingMillis: Long,
    /** Last 5 seconds of the period: ring and code switch to the error colour. */
    val isExpiring: Boolean,
)

data class VaultUiState(
    val isLoading: Boolean = true,
    val query: String = "",
    val accounts: List<AccountCodeUi> = emptyList(),
    val totalCount: Int = 0,
    val pendingDelete: AccountCodeUi? = null,
)

sealed interface VaultAction {
    data class QueryChanged(val query: String) : VaultAction
    data class Copy(val id: Long) : VaultAction
    data class RequestDelete(val id: Long) : VaultAction
    data object ConfirmDelete : VaultAction
    data object DismissDelete : VaultAction
}

sealed interface VaultEffect {
    data class CodeCopied(val label: String) : VaultEffect
    data class AccountDeleted(val label: String) : VaultEffect
    data class AccountAdded(val label: String) : VaultEffect
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VaultViewModel @Inject constructor(
    observeVaultCodes: ObserveVaultCodesUseCase,
    private val deleteAccount: DeleteAccountUseCase,
    appLockManager: AppLockManager,
    private val clipboard: SecureClipboard,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val pendingDeleteId = MutableStateFlow<Long?>(null)
    private val _effects = Channel<VaultEffect>(Channel.BUFFERED)
    val effects: Flow<VaultEffect> = _effects.receiveAsFlow()

    /** Decrypted data exists only while unlocked: locking switches the source off and drops it. */
    private val codes: Flow<List<AccountCode>?> = appLockManager.state.flatMapLatest { lock ->
        if (lock == AppLockState.Unlocked) observeVaultCodes() else flowOf(null)
    }

    val uiState: StateFlow<VaultUiState> = combine(codes, query, pendingDeleteId) { codes, query, pendingId ->
        if (codes == null) {
            VaultUiState(isLoading = true, query = query)
        } else {
            val all = codes.map { it.toUi() }
            VaultUiState(
                isLoading = false,
                query = query,
                accounts = all.filter { it.matches(query) },
                totalCount = all.size,
                pendingDelete = all.firstOrNull { it.id == pendingId },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VaultUiState())

    init {
        // Add flows report back through this entry's SavedStateHandle (only a label, never a secret).
        viewModelScope.launch {
            savedStateHandle.getStateFlow<String?>(KEY_ADDED_LABEL, null).filterNotNull().collect { label ->
                savedStateHandle[KEY_ADDED_LABEL] = null
                _effects.send(VaultEffect.AccountAdded(label))
            }
        }
    }

    fun onAction(action: VaultAction) {
        when (action) {
            is VaultAction.QueryChanged -> query.value = action.query.take(MAX_QUERY_LENGTH)
            is VaultAction.Copy -> copy(action.id)
            is VaultAction.RequestDelete -> pendingDeleteId.value = action.id
            VaultAction.DismissDelete -> pendingDeleteId.value = null
            VaultAction.ConfirmDelete -> confirmDelete()
        }
    }

    private fun copy(id: Long) {
        val item = uiState.value.accounts.firstOrNull { it.id == id } ?: return
        clipboard.copySensitive(item.label, item.code)
        viewModelScope.launch { _effects.send(VaultEffect.CodeCopied(item.label)) }
    }

    private fun confirmDelete() {
        val item = uiState.value.pendingDelete ?: return
        pendingDeleteId.value = null
        viewModelScope.launch {
            deleteAccount(item.id)
            _effects.send(VaultEffect.AccountDeleted(item.label))
        }
    }

    private fun AccountCode.toUi() = AccountCodeUi(
        id = accountId,
        issuer = issuer,
        accountName = accountName,
        label = label,
        code = code.value,
        periodMillis = code.periodMillis,
        remainingMillis = code.remainingMillis,
        isExpiring = code.isExpiringSoon(),
    )

    private fun AccountCodeUi.matches(query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || issuer.contains(q, ignoreCase = true) || accountName.contains(q, ignoreCase = true)
    }

    companion object {
        const val KEY_ADDED_LABEL = "added_account_label"
        private const val MAX_QUERY_LENGTH = 100
    }
}
