package com.keyvault.twofa.ui.vault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.keyvault.twofa.R
import com.keyvault.twofa.ui.common.CollectEffects
import kotlinx.coroutines.launch

@Composable
fun VaultScreen(
    onLockNow: () -> Unit,
    onScanQr: () -> Unit,
    onManualEntry: () -> Unit,
    viewModel: VaultViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    CollectEffects(viewModel.effects) { effect ->
        val message = when (effect) {
            is VaultEffect.CodeCopied -> resources.getString(R.string.vault_code_copied, effect.label)
            is VaultEffect.AccountDeleted -> resources.getString(R.string.vault_account_deleted, effect.label)
            is VaultEffect.AccountAdded -> resources.getString(R.string.vault_account_added, effect.label)
        }
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    VaultContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onAction = viewModel::onAction,
        onLockNow = onLockNow,
        onScanQr = onScanQr,
        onManualEntry = onManualEntry,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VaultContent(
    state: VaultUiState,
    snackbarHostState: SnackbarHostState,
    onAction: (VaultAction) -> Unit,
    onLockNow: () -> Unit,
    onScanQr: () -> Unit,
    onManualEntry: () -> Unit,
) {
    var showAddSheet by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.vault_title)) },
                    actions = {
                        IconButton(onClick = onLockNow) {
                            Icon(painterResource(R.drawable.ic_lock), contentDescription = stringResource(R.string.vault_lock_now))
                        }
                    },
                )
                if (state.totalCount > 0) {
                    SearchField(query = state.query, onQueryChange = { onAction(VaultAction.QueryChanged(it)) })
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddSheet = true },
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(R.string.vault_add)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> Unit // decryption takes milliseconds; avoid a spinner flash
            state.totalCount == 0 -> CenteredMessage(
                title = stringResource(R.string.vault_empty_title),
                body = stringResource(R.string.vault_empty_body),
                modifier = Modifier.padding(padding),
            )
            state.accounts.isEmpty() -> CenteredMessage(
                title = stringResource(R.string.vault_no_matches, state.query.trim()),
                body = null,
                modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 88.dp, // keep the last row clear of the FAB
                ),
            ) {
                items(state.accounts, key = { it.id }) { item ->
                    AccountRow(
                        item = item,
                        onCopy = { onAction(VaultAction.Copy(item.id)) },
                        onDelete = { onAction(VaultAction.RequestDelete(item.id)) },
                        modifier = Modifier.animateItem(),
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    state.pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { onAction(VaultAction.DismissDelete) },
            icon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
            title = { Text(stringResource(R.string.vault_delete_title)) },
            text = { Text(stringResource(R.string.vault_delete_body, item.label)) },
            confirmButton = {
                TextButton(onClick = { onAction(VaultAction.ConfirmDelete) }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { onAction(VaultAction.DismissDelete) }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_qr_scanner), contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onScanQr()
                    },
                ) { Text(stringResource(R.string.add_sheet_scan)) }
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_keyboard), contentDescription = null) },
                    modifier = Modifier.clickable {
                        showAddSheet = false
                        onManualEntry()
                    },
                ) { Text(stringResource(R.string.add_sheet_manual)) }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        placeholder = { Text(stringResource(R.string.vault_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.vault_clear_search))
                }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
private fun CenteredMessage(title: String, body: String?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            body?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
