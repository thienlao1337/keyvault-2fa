package com.keyvault.twofa

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.keyvault.twofa.security.AppLockLifecycleObserver
import com.keyvault.twofa.security.AppLockManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class KeyVaultApp : Application() {

    @Inject
    lateinit var appLockManager: AppLockManager

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(AppLockLifecycleObserver(appLockManager))
    }
}
