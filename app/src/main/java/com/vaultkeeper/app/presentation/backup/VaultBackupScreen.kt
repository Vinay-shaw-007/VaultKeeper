package com.vaultkeeper.app.presentation.backup

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.usecase.ExportVaultUseCase
import com.vaultkeeper.app.presentation.components.LoadingLine
import com.vaultkeeper.app.presentation.components.PinDots
import com.vaultkeeper.app.presentation.components.PinPad
import com.vaultkeeper.app.presentation.components.PinStatusLine
import com.vaultkeeper.app.presentation.components.SecretField
import com.vaultkeeper.app.presentation.lock.GateUiState
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// LEARN: The only way data leaves this app, and the only way it comes back.
//
// Both passphrase fields live here in `remember` -- not `rememberSaveable`, and never in the
// ViewModel. That is the same rule LockScreen applies to the PIN and for the same reason: saved
// instance state is written to disk by the framework, so a saveable passphrase would be the
// plaintext key to an entire vault export sitting in a file the app does not control. The cost is
// that rotating the device mid-entry clears the fields, which is the right trade here.
//
// LEARN: The warning text is not decoration. Everything else in this app is protected by something
// the user cannot lose control of -- a key sealed in the TEE, a lockout they cannot reset, a
// database they cannot decrypt off-device. An export file inverts all of it, and the user is the
// only one who can judge where it is safe to put it. Telling them plainly is part of the feature.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultBackupScreen(
    onBack: () -> Unit,
    onImportCsv: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VaultBackupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()

    val exportPassphrase = remember { TextFieldState() }
    val exportConfirmation = remember { TextFieldState() }
    val importPassphrase = remember { TextFieldState() }

    val activity = LocalActivity.current as? FragmentActivity
    val biometricReady = activity != null && viewModel.gate.biometricReady

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(VaultBackupViewModel.MIME_TYPE),
    ) { uri ->
        if (uri == null) {
            // The user backed out of the picker. Abandoning the export is what puts the re-auth
            // gate back in front of the next attempt -- without this, a cancel would leave the
            // flow authenticated and the next tap would skip the prompt.
            viewModel.cancelExport()
        } else {
            viewModel.exportTo(uri.toString())
            exportPassphrase.clearText()
            exportConfirmation.clearText()
        }
    }

    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { viewModel.onImportFileSelected(it.toString()) } }

    // Only while this screen is in front. Sealing a large vault takes seconds, and Android refuses to
    // open the picker for an app that has gone to the background in the meantime.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.createDocumentRequest.collect { createDocument.launch(it) }
        }
    }

    if (state.exportStage == ExportStage.AwaitingReauth) {
        val gate by viewModel.gate.ui.collectAsStateWithLifecycle()
        ReauthDialog(
            gate = gate,
            biometricReady = biometricReady,
            onDigit = viewModel.gate::dismissError,
            onSubmitPin = { pin -> viewModel.submitReauthPin(pin, exportPassphrase.text.toString()) },
            onUseBiometric = {
                activity?.let { viewModel.reauthWithBiometric(it, exportPassphrase.text.toString()) }
            },
            onDismiss = viewModel::cancelExport,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Backup & restore") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
        ) {
            // Above the part that scrolls, not at the top of it. The Import button is at the bottom
            // of a page longer than most phones, so its answer used to appear out of sight, and an
            // import that had worked looked like one that had done nothing.
            state.message?.let { message ->
                MessageBanner(
                    message = message,
                    onDismiss = viewModel::dismissMessage,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ExportCard(
                    status = status,
                    onRemindersChange = viewModel::onRemindersChange,
                    passphrase = exportPassphrase,
                    confirmation = exportConfirmation,
                    enabled = !state.busy,
                    working = state.exportStage == ExportStage.Working,
                    onExport = {
                        viewModel.beginExport(
                            exportPassphrase.text.toString(),
                            exportConfirmation.text.toString(),
                        )
                    },
                )

                ImportCard(
                    selectedFile = state.selectedImportUri,
                    passphrase = importPassphrase,
                    enabled = !state.busy,
                    working = state.importing,
                    onChooseFile = { openDocument.launch(arrayOf("*/*")) },
                    onClearFile = {
                        viewModel.clearImportFile()
                        importPassphrase.clearText()
                    },
                    onImport = {
                        state.selectedImportUri?.let { uri ->
                            viewModel.import(uri, importPassphrase.text.toString())
                            importPassphrase.clearText()
                        }
                    },
                )

                MoveInCard(enabled = !state.busy, onImportCsv = onImportCsv)
            }
        }
    }
}

@Composable
private fun MessageBanner(
    message: BackupMessage,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (message.isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "Dismiss",
                )
            }
        }
    }
}

@Composable
private fun ExportCard(
    status: BackupStatus?,
    onRemindersChange: (Boolean) -> Unit,
    passphrase: TextFieldState,
    confirmation: TextFieldState,
    enabled: Boolean,
    working: Boolean,
    onExport: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Export vault", style = MaterialTheme.typography.titleMedium)
            if (status == null) {
                LoadingLine()
            } else {
                Text(
                    text = statusText(status),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Writes every credential to an encrypted file you choose the location " +
                    "for. This is the only way to move your vault to a new phone — the key that " +
                    "protects it here cannot leave this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Choose a passphrase you do not use anywhere else, and store it " +
                    "separately from the file. Anyone who has both has every password. If you " +
                    "forget it, the file cannot be recovered.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )

            SecretField(
                state = passphrase,
                label = "Export passphrase",
                noun = "passphrase",
                enabled = enabled,
                supportingText = "At least ${ExportVaultUseCase.MIN_PASSPHRASE_LENGTH} characters",
            )
            SecretField(
                state = confirmation,
                label = "Confirm passphrase",
                noun = "passphrase",
                enabled = enabled,
            )

            Button(
                onClick = onExport,
                enabled = enabled && passphrase.text.isNotEmpty() && confirmation.text.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (working) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 8.dp),
                        strokeWidth = 2.dp,
                    )
                    Text("Encrypting…")
                } else {
                    Text("Export vault")
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = status?.remindersOn ?: true,
                        enabled = status != null,
                        role = Role.Switch,
                        onValueChange = onRemindersChange,
                    ),
            ) {
                Text(
                    text = "Remind me when a backup is due",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 16.dp),
                )
                Switch(
                    checked = status?.remindersOn ?: true,
                    onCheckedChange = null,
                    enabled = status != null,
                )
            }
        }
    }
}

private fun statusText(status: BackupStatus): String {
    val last = status.lastBackupAt
        ?: return "No backup has been made on this phone yet."
    val date = Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
    val since = when (status.unsaved) {
        0 -> "Nothing has been added or changed since."
        1 -> "1 login has been added or changed since."
        else -> "${status.unsaved} logins have been added or changed since."
    }
    return "Last backup: $date. $since"
}

@Composable
private fun ImportCard(
    selectedFile: String?,
    passphrase: TextFieldState,
    enabled: Boolean,
    working: Boolean,
    onChooseFile: () -> Unit,
    onClearFile: () -> Unit,
    onImport: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Import a VaultKeeper export", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Adds the credentials in an export file to this vault. Nothing already " +
                    "here is changed or removed, so importing the same file twice leaves " +
                    "duplicates you can delete.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (selectedFile == null) {
                OutlinedButton(
                    onClick = onChooseFile,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Choose file…")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        // The display name is not worth a ContentResolver query here; the picker
                        // already showed the user exactly which file they chose.
                        text = "File selected",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClearFile, enabled = enabled) { Text("Change") }
                }
                SecretField(
                    state = passphrase,
                    label = "Passphrase for this file",
                    noun = "passphrase",
                    enabled = enabled,
                )
                Button(
                    onClick = onImport,
                    enabled = enabled && passphrase.text.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (working) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(end = 8.dp),
                            strokeWidth = 2.dp,
                        )
                        Text("Decrypting…")
                    } else {
                        Text("Import")
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveInCard(enabled: Boolean, onImportCsv: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Import from another app", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Brings in the CSV file that browsers and other password managers export.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onImportCsv,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Import a CSV file…")
            }
        }
    }
}

/**
 * The re-authentication gate in front of an export.
 *
 * A dialog rather than a destination, unlike LockScreen. The reasoning that makes LockScreen a
 * destination -- that a dialog would leave the credential list composed and screenshot-able behind
 * it -- does not apply: this sits over the backup screen, which shows no credentials at all.
 *
 * The entered PIN lives here in `remember` and reaches the ViewModel only as a call argument.
 */
@Composable
private fun ReauthDialog(
    gate: GateUiState,
    biometricReady: Boolean,
    onDigit: () -> Unit,
    onSubmitPin: (String) -> Unit,
    onUseBiometric: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var submittedLength by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm it is you") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                // On its side a phone has no room for this many rows, and a dialog does not scroll
                // by itself: the last row of keys was out of reach.
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "An export contains every password in your vault.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PinDots(enteredCount = if (gate.checking) submittedLength else pin.length)
                PinStatusLine(gate.status)
                PinPad(
                    enabled = gate.keysEnabled,
                    onDigit = { digit ->
                        if (pin.length < PinManager.MAX_PIN_LENGTH) {
                            onDigit()
                            pin += digit
                        }
                    },
                    onBackspace = { pin = pin.dropLast(1) },
                    onConfirm = {
                        submittedLength = pin.length
                        onSubmitPin(pin)
                        pin = ""
                    },
                    confirmEnabled = pin.length >= PinManager.MIN_UNLOCK_PIN_LENGTH,
                )
                if (biometricReady) {
                    HorizontalDivider()
                    TextButton(onClick = onUseBiometric, enabled = !gate.checking) {
                        Text("Use biometric")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


@Preview(showBackground = true)
@Composable
private fun ExportCardPreview() {
    VaultKeeperTheme {
        ExportCard(
            status = BackupStatus(total = 24, unsaved = 3, lastBackupAt = 1_790_000_000_000L, remindersOn = true),
            onRemindersChange = {},
            passphrase = remember { TextFieldState("correct horse battery") },
            confirmation = remember { TextFieldState("correct horse battery") },
            enabled = true,
            working = false,
            onExport = {},
        )
    }
}

@Preview(showBackground = true, name = "Import, file chosen")
@Composable
private fun ImportCardPreview() {
    VaultKeeperTheme {
        ImportCard(
            selectedFile = "content://downloads/1",
            passphrase = remember { TextFieldState() },
            enabled = true,
            working = false,
            onChooseFile = {},
            onClearFile = {},
            onImport = {},
        )
    }
}
