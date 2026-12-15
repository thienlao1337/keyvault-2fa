package com.keyvault.twofa.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Bridges ProcessLifecycleOwner (whole app foreground/background) to [AppLockManager]. */
class AppLockLifecycleObserver(private val appLockManager: AppLockManager) : DefaultLifecycleObserver {
    override fun onStart(owner: LifecycleOwner) = appLockManager.onAppForegrounded()
    override fun onStop(owner: LifecycleOwner) = appLockManager.onAppBackgrounded()
}
