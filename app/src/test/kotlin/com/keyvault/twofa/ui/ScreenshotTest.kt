package com.keyvault.twofa.ui

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.github.takahirom.roborazzi.captureRoboImage
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.result.DomainResult
import com.keyvault.twofa.domain.validation.AccountDraft
import com.keyvault.twofa.domain.validation.AccountField
import com.keyvault.twofa.domain.validation.AccountValidator
import com.keyvault.twofa.security.AuthAvailability
import com.keyvault.twofa.ui.lock.LockContent
import com.keyvault.twofa.ui.lock.LockUiState
import com.keyvault.twofa.ui.manual.ManualEntryContent
import com.keyvault.twofa.ui.manual.ManualEntryUiState
import com.keyvault.twofa.ui.theme.KeyVaultTheme
import com.keyvault.twofa.ui.vault.AccountCodeUi
import com.keyvault.twofa.ui.vault.VaultContent
import com.keyvault.twofa.ui.vault.VaultUiState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the stateless screens on the JVM (no emulator) and saves PNGs.
 *
 * Record:  ./gradlew :app:recordRoborazziDebug   → app/build/outputs/roborazzi/
 * Verify:  ./gradlew :app:verifyRoborazziDebug   (fails on visual changes)
 *
 * A plain [Application] keeps Hilt, Room and the Keystore out of the picture: only UI is drawn.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w400dp-h860dp-xxhdpi")
class ScreenshotTest {

    @Test
    fun lock_available() = capture("lock_available") {
        LockContent(LockUiState(availability = AuthAvailability.Available), onUnlock = {}, onOpenSecuritySettings = {})
    }

    @Test
    fun lock_noDeviceCredential() = capture("lock_no_credential") {
        LockContent(LockUiState(availability = AuthAvailability.NoDeviceCredential), onUnlock = {}, onOpenSecuritySettings = {})
    }

    @Test
    fun vault_empty() = capture("vault_empty") {
        Vault(VaultUiState(isLoading = false))
    }

    @Test
    fun vault_accounts() = capture("vault_accounts") {
        Vault(VaultUiState(isLoading = false, accounts = sampleAccounts, totalCount = sampleAccounts.size))
    }

    @Test
    fun vault_accounts_dark() = capture("vault_accounts_dark", darkTheme = true) {
        Vault(VaultUiState(isLoading = false, accounts = sampleAccounts, totalCount = sampleAccounts.size))
    }

    @Test
    fun vault_search() {
        val matches = sampleAccounts.filter { it.issuer.contains("Git", ignoreCase = true) }
        capture("vault_search") {
            Vault(VaultUiState(isLoading = false, query = "git", accounts = matches, totalCount = sampleAccounts.size))
        }
    }

    @Test
    fun vault_deleteDialog() {
        val state = VaultUiState(
            isLoading = false,
            accounts = sampleAccounts,
            totalCount = sampleAccounts.size,
            pendingDelete = sampleAccounts[1],
        )
        capture("vault_delete_dialog") { Vault(state) }
    }

    @Test
    fun manualEntry_empty() = capture("manual_empty") {
        ManualEntryContent(state = ManualEntryUiState(), onAction = {}, onBack = {})
    }

    @Test
    fun manualEntry_errors() {
        val draft = AccountDraft(issuer = "GitHub", accountName = "", secret = "JBSWY3DP!", period = "5")
        capture("manual_errors") {
            ManualEntryContent(
                state = ManualEntryUiState(draft = draft, errors = errorsOf(draft), touched = AccountField.entries.toSet()),
                onAction = {},
                onBack = {},
            )
        }
    }

    @Test
    fun manualEntry_valid() {
        val draft = AccountDraft(
            issuer = "Proton",
            accountName = "me@proton.me",
            secret = "JBSWY3DPEHPK3PXP",
            algorithm = OtpAlgorithm.SHA256,
            digits = 8,
        )
        capture("manual_valid") {
            ManualEntryContent(
                state = ManualEntryUiState(draft = draft, errors = errorsOf(draft), touched = AccountField.entries.toSet()),
                onAction = {},
                onBack = {},
            )
        }
    }

    // ---------------------------------------------------------------------------------------------

    @Composable
    private fun Vault(state: VaultUiState) {
        VaultContent(
            state = state,
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
            onLockNow = {},
            onScanQr = {},
            onManualEntry = {},
        )
    }

    private fun capture(name: String, darkTheme: Boolean = false, content: @Composable () -> Unit) {
        captureRoboImage(path(name)) { Themed(darkTheme, content) }
    }

    @Composable
    private fun Themed(darkTheme: Boolean, content: @Composable () -> Unit) {
        // Fixed palette: dynamic colour would depend on the host's wallpaper.
        KeyVaultTheme(darkTheme = darkTheme, dynamicColor = false, content = content)
    }

    private fun path(name: String) = "build/outputs/roborazzi/$name.png"

    private fun errorsOf(draft: AccountDraft) = when (val result = AccountValidator.validate(draft)) {
        is DomainResult.Success -> emptyMap()
        is DomainResult.Failure -> result.error
    }

    private companion object {
        private const val PERIOD = 30_000L

        val sampleAccounts = listOf(
            account(1, "GitHub", "octocat", "492039", remaining = 21_000),
            account(2, "Google", "alice@gmail.com", "287082", remaining = 21_000),
            account(3, "Proton", "alice@proton.me", "35491733", remaining = 21_000),
            account(4, "AWS", "root", "081804", remaining = 3_000, expiring = true),
            account(5, "", "homelab", "754210", remaining = 12_000),
            account(6, "GitLab", "alice", "306214", remaining = 21_000),
        )

        fun account(id: Long, issuer: String, name: String, code: String, remaining: Long, expiring: Boolean = false) =
            AccountCodeUi(
                id = id,
                issuer = issuer,
                accountName = name,
                label = if (issuer.isBlank()) name else "$issuer ($name)",
                code = code,
                periodMillis = PERIOD,
                remainingMillis = remaining,
                isExpiring = expiring,
            )
    }
}
