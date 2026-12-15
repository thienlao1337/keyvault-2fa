package com.keyvault.twofa

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.keyvault.twofa.ui.navigation.KeyVaultRoot
import com.keyvault.twofa.ui.theme.KeyVaultTheme
import dagger.hilt.android.AndroidEntryPoint

/** FragmentActivity (not plain ComponentActivity) because BiometricPrompt hosts a fragment. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Blocks screenshots, screen recording and the recents-screen thumbnail.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent {
            KeyVaultTheme {
                KeyVaultRoot()
            }
        }
    }
}
