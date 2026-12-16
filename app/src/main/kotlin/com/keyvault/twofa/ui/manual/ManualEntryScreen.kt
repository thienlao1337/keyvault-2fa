package com.keyvault.twofa.ui.manual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.keyvault.twofa.R
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.validation.AccountField
import com.keyvault.twofa.ui.common.CollectEffects
import com.keyvault.twofa.ui.common.fieldErrorText
import kotlinx.coroutines.flow.drop

@Composable
fun ManualEntryScreen(
    onBack: () -> Unit,
    onAdded: (label: String) -> Unit,
    viewModel: ManualEntryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is ManualEntryEffect.Added -> onAdded(effect.label)
        }
    }
    ManualEntryContent(state = state, onAction = viewModel::onAction, onBack = onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManualEntryContent(
    state: ManualEntryUiState,
    onAction: (ManualEntryAction) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.manual_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FormField(
                value = state.draft.issuer,
                onValueChange = { onAction(ManualEntryAction.IssuerChanged(it)) },
                label = stringResource(R.string.manual_issuer),
                error = state.visibleError(AccountField.ISSUER)?.let { fieldErrorText(it) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            )
            FormField(
                value = state.draft.accountName,
                onValueChange = { onAction(ManualEntryAction.AccountNameChanged(it)) },
                label = stringResource(R.string.manual_account_name),
                error = state.visibleError(AccountField.ACCOUNT_NAME)?.let { fieldErrorText(it) },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            )
            SecretField(state = state, onAction = onAction)

            Text(
                stringResource(R.string.manual_advanced),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(R.string.manual_algorithm), style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                OtpAlgorithm.entries.forEachIndexed { index, algorithm ->
                    SegmentedButton(
                        selected = state.draft.algorithm == algorithm,
                        onClick = { onAction(ManualEntryAction.AlgorithmChanged(algorithm)) },
                        shape = SegmentedButtonDefaults.itemShape(index, OtpAlgorithm.entries.size),
                    ) { Text(algorithm.name) }
                }
            }

            Text(stringResource(R.string.manual_digits), style = MaterialTheme.typography.labelLarge)
            val digitOptions = OtpParams.SUPPORTED_DIGITS.sorted()
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                digitOptions.forEachIndexed { index, digits ->
                    SegmentedButton(
                        selected = state.draft.digits == digits,
                        onClick = { onAction(ManualEntryAction.DigitsChanged(digits)) },
                        shape = SegmentedButtonDefaults.itemShape(index, digitOptions.size),
                    ) { Text(digits.toString()) }
                }
            }

            FormField(
                value = state.draft.period,
                onValueChange = { onAction(ManualEntryAction.PeriodChanged(it)) },
                label = stringResource(R.string.manual_period),
                error = state.visibleError(AccountField.PERIOD)?.let { fieldErrorText(it) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            )

            if (state.isDuplicate) {
                Text(stringResource(R.string.error_duplicate), color = MaterialTheme.colorScheme.error)
            }

            Button(
                onClick = { onAction(ManualEntryAction.Save) },
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

/**
 * State-based secure field: copy/cut are disabled, the IME is told it is a password (no learning or
 * suggestions). Its TextFieldState is deliberately `remember`, not saveable, so the key never ends up
 * in the saved-instance-state Bundle. Edits flow one way into the ViewModel, which validates them.
 */
@Composable
private fun SecretField(state: ManualEntryUiState, onAction: (ManualEntryAction) -> Unit) {
    val secretState = remember { TextFieldState(state.draft.secret) }
    val currentOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(secretState) {
        snapshotFlow { secretState.text.toString() }
            .drop(1) // the initial value is already in the ViewModel
            .collect { currentOnAction(ManualEntryAction.SecretChanged(it)) }
    }
    val error = state.visibleError(AccountField.SECRET)
    OutlinedSecureTextField(
        state = secretState,
        label = { Text(stringResource(R.string.manual_secret)) },
        modifier = Modifier.fillMaxWidth(),
        isError = error != null,
        supportingText = error?.let { { Text(fieldErrorText(it)) } },
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        textObfuscationMode = if (state.showSecret) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        trailingIcon = {
            IconButton(onClick = { onAction(ManualEntryAction.ToggleSecretVisibility) }) {
                Icon(
                    painterResource(if (state.showSecret) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    contentDescription = stringResource(if (state.showSecret) R.string.manual_hide_secret else R.string.manual_show_secret),
                )
            }
        },
    )
}

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    keyboardOptions: KeyboardOptions,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = keyboardOptions,
    )
}
