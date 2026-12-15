package com.keyvault.twofa.security

import androidx.annotation.MainThread
import com.keyvault.twofa.di.ApplicationScope
import com.keyvault.twofa.domain.model.AutoLockTimeout
import com.keyvault.twofa.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AppLockState {
    data object Locked : AppLockState
    data object Unlocked : AppLockState
}

/** Monotonic time source (SystemClock.elapsedRealtime in production). */
fun interface ElapsedClock {
    fun elapsedMillis(): Long
}

/**
 * Single source of truth for the app lock.
 *
 * - Every process starts [AppLockState.Locked] (cold start always needs authentication).
 * - When the app goes to the background, a lock is scheduled after the configured timeout
 *   ("Immediately" locks at once). On return the elapsed monotonic time is checked again, because
 *   a cached process may be frozen and the scheduled job may never have run.
 * - [suppressNextLock] gives a bounded grace period for our own trips to system UI
 *   (Storage Access Framework picker), so "Immediately" does not lock mid-export.
 */
@Singleton
class AppLockManager @Inject constructor(
    settingsRepository: SettingsRepository,
    private val clock: ElapsedClock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AppLockState>(AppLockState.Locked)
    val state: StateFlow<AppLockState> = _state.asStateFlow()

    // Pessimistic until the stored preference has loaded.
    private val timeout: StateFlow<AutoLockTimeout> =
        settingsRepository.autoLockTimeout.stateIn(scope, SharingStarted.Eagerly, AutoLockTimeout.IMMEDIATELY)

    private var backgroundedAt: Long? = null
    private var suppressUntil: Long? = null
    private var lockJob: Job? = null

    @MainThread
    fun unlock() {
        _state.value = AppLockState.Unlocked
    }

    fun lock() {
        _state.value = AppLockState.Locked
    }

    /** Call right before launching a system activity that should not trigger an "Immediately" lock. */
    @MainThread
    fun suppressNextLock() {
        suppressUntil = clock.elapsedMillis() + SUPPRESS_START_WINDOW_MILLIS
    }

    @MainThread
    fun onAppBackgrounded() {
        if (_state.value != AppLockState.Unlocked) return
        val now = clock.elapsedMillis()
        backgroundedAt = now
        val limit = lockLimit(leftAt = now)
        lockJob?.cancel()
        if (limit == 0L) {
            lock()
        } else {
            lockJob = scope.launch {
                delay(limit)
                lock()
            }
        }
    }

    @MainThread
    fun onAppForegrounded() {
        lockJob?.cancel()
        lockJob = null
        val leftAt = backgroundedAt ?: return
        backgroundedAt = null
        val limit = lockLimit(leftAt)
        suppressUntil = null
        if (clock.elapsedMillis() - leftAt >= limit) lock()
    }

    private fun lockLimit(leftAt: Long): Long {
        val configured = timeout.value.millis
        val suppressed = suppressUntil?.let { leftAt <= it } == true
        return if (suppressed) maxOf(configured, SUPPRESSED_MAX_AWAY_MILLIS) else configured
    }

    internal companion object {
        /** The suppressed trip must start within this window after [suppressNextLock]. */
        const val SUPPRESS_START_WINDOW_MILLIS = 10_000L

        /** A suppressed trip may last this long before the vault locks anyway. */
        const val SUPPRESSED_MAX_AWAY_MILLIS = 5 * 60_000L
    }
}
