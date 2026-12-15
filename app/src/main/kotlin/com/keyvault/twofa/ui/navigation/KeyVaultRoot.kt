package com.keyvault.twofa.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.keyvault.twofa.security.AppLockManager
import com.keyvault.twofa.security.AppLockState
import com.keyvault.twofa.ui.lock.LockScreen
import com.keyvault.twofa.ui.manual.ManualEntryScreen
import com.keyvault.twofa.ui.scan.ScanScreen
import com.keyvault.twofa.ui.vault.VaultScreen
import com.keyvault.twofa.ui.vault.VaultViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class RootViewModel @Inject constructor(private val appLockManager: AppLockManager) : ViewModel() {
    val lockState: StateFlow<AppLockState> = appLockManager.state
    fun lockNow() = appLockManager.lock()
}

/**
 * The lock is a gate around the whole app, not a destination: while locked nothing behind it is
 * composed. The NavController is hoisted above the gate, so the back stack survives lock/unlock.
 */
@Composable
fun KeyVaultRoot(viewModel: RootViewModel = hiltViewModel()) {
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    when (lockState) {
        AppLockState.Locked -> LockScreen()
        AppLockState.Unlocked -> KeyVaultNavHost(navController, onLockNow = viewModel::lockNow)
    }
}

@Composable
private fun KeyVaultNavHost(navController: NavHostController, onLockNow: () -> Unit) {
    /** Pops back to the vault and hands it the label for the "added" snackbar. */
    fun returnToVault(addedLabel: String) {
        navController.getBackStackEntry<VaultRoute>().savedStateHandle[VaultViewModel.KEY_ADDED_LABEL] = addedLabel
        navController.popBackStack<VaultRoute>(inclusive = false)
    }

    NavHost(navController = navController, startDestination = VaultRoute) {
        composable<VaultRoute> {
            VaultScreen(
                onLockNow = onLockNow,
                onScanQr = { navController.navigate(ScanRoute) { launchSingleTop = true } },
                onManualEntry = { navController.navigate(ManualEntryRoute) { launchSingleTop = true } },
            )
        }
        composable<ScanRoute> {
            ScanScreen(
                onBack = { navController.popBackStack() },
                onManualEntry = {
                    navController.navigate(ManualEntryRoute) {
                        popUpTo<ScanRoute> { inclusive = true }
                    }
                },
                onAdded = ::returnToVault,
            )
        }
        composable<ManualEntryRoute> {
            ManualEntryScreen(
                onBack = { navController.popBackStack() },
                onAdded = ::returnToVault,
            )
        }
    }
}
