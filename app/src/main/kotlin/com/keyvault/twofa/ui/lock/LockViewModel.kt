package com.keyvault.twofa.ui.lock

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.keyvault.twofa.security.AppLockManager
import com.keyvault.twofa.security.AppLockState
import com.keyvault.twofa.security.AuthAvailability
import com.keyvault.twofa.security.AuthResult
import com.keyvault.twofa.security.BiometricAuthenticator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LockUiState(
    val availability: AuthAvailability = AuthAvailability.Available,
    val isPromptShowing: Boolean = false,
    /** Localized message from the system prompt, shown under the Unlock button. */
    val errorMessage: String? = null,
)

@HiltViewModel
class LockViewModel @Inject constructor(
    private val appLockManager: AppLockManager,
    private val authenticator: BiometricAuthenticator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LockUiState(availability = authenticator.availability()))
    val uiState: StateFlow<LockUiState> = _uiState.asStateFlow()

    /**
     * The prompt opens by itself once per lock. Without this, cancelling the device-credential
     * screen (a separate activity on older APIs) would resume us and reopen the prompt forever.
     */
    private var autoPromptPending = true

    init {
        viewModelScope.launch {
            appLockManager.state.collect { if (it == AppLockState.Locked) autoPromptPending = true }
        }
    }

    /** Called on every resume: the user may have just set up a screen lock in Settings. */
    fun refreshAvailability() {
        _uiState.update { it.copy(availability = authenticator.availability()) }
    }

    fun consumeAutoPrompt(): Boolean = autoPromptPending.also { autoPromptPending = false }

    fun authenticate(activity: FragmentActivity, title: String, subtitle: String) {
        val current = _uiState.value
        if (current.isPromptShowing || current.availability != AuthAvailability.Available) return
        _uiState.update { it.copy(isPromptShowing = true, errorMessage = null) }
        viewModelScope.launch {
            val result = authenticator.authenticate(activity, title, subtitle)
            _uiState.update {
                it.copy(isPromptShowing = false, errorMessage = (result as? AuthResult.Error)?.message)
            }
            if (result == AuthResult.Success) appLockManager.unlock()
        }
    }
}
