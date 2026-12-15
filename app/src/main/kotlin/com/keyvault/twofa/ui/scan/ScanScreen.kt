package com.keyvault.twofa.ui.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.keyvault.twofa.R
import com.keyvault.twofa.ui.common.CollectEffects
import com.keyvault.twofa.ui.common.findActivity
import com.keyvault.twofa.ui.common.parseErrorText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onManualEntry: () -> Unit,
    onAdded: (label: String) -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var hasPermission by rememberSaveable { mutableStateOf(context.hasCameraPermission()) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        askedOnce = true
    }
    LaunchedEffect(Unit) {
        if (!hasPermission && !askedOnce) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    // The user may grant it in system Settings and come back.
    LifecycleResumeEffect(Unit) {
        hasPermission = context.hasCameraPermission()
        onPauseOrDispose { }
    }
    val canAskAgain = !askedOnce ||
        context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true

    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is ScanEffect.Added -> onAdded(effect.label)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (hasPermission) {
                QrCameraPreview(onQrCode = viewModel::onQrCodeDetected, modifier = Modifier.fillMaxSize())
                Viewfinder(Modifier.align(Alignment.Center))
                state.error?.let { error ->
                    ErrorBanner(
                        text = when (error) {
                            is ScanError.Invalid -> parseErrorText(error.reason)
                            ScanError.Duplicate -> stringResource(R.string.error_duplicate)
                        },
                        modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                    )
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(R.string.scan_hint),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    FilledTonalButton(onClick = onManualEntry) { Text(stringResource(R.string.scan_enter_manually)) }
                }
            } else {
                PermissionRationale(
                    canAskAgain = canAskAgain,
                    onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                    onManualEntry = onManualEntry,
                )
            }
        }
    }

    state.pending?.let { pending ->
        AlertDialog(
            onDismissRequest = { if (!state.isSaving) viewModel.onDismissConfirmation() },
            title = { Text(stringResource(R.string.scan_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (pending.issuer.isNotBlank()) Text(pending.issuer, style = MaterialTheme.typography.titleMedium)
                    if (pending.accountName.isNotBlank()) Text(pending.accountName)
                    Text(
                        stringResource(
                            R.string.scan_confirm_details,
                            pending.params.algorithm.name,
                            pending.params.digits,
                            pending.params.periodSeconds,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::onConfirm, enabled = !state.isSaving) {
                    Text(stringResource(if (state.isSaving) R.string.scan_saving else R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDismissConfirmation, enabled = !state.isSaving) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun Viewfinder(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(240.dp)
            .border(BorderStroke(3.dp, Color.White.copy(alpha = 0.9f)), RoundedCornerShape(24.dp)),
    )
}

@Composable
private fun ErrorBanner(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Text(text, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PermissionRationale(
    canAskAgain: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onManualEntry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.ic_qr_scanner),
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(R.string.scan_permission_title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
        )
        Text(
            stringResource(R.string.scan_permission_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = if (canAskAgain) onRequest else onOpenSettings, modifier = Modifier.padding(top = 32.dp)) {
            Text(stringResource(if (canAskAgain) R.string.scan_permission_grant else R.string.scan_permission_settings))
        }
        TextButton(onClick = onManualEntry, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.scan_enter_manually))
        }
    }
}

private fun android.content.Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
