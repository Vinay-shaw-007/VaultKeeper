package com.vaultkeeper.app.presentation.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.security.LockTimeout
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import kotlinx.coroutines.launch

// LEARN: The few things about the app a person sets once and then forgets. Groups, backup and
// autofill stay in the list's own menu: those are things to do, and burying them one level deeper to
// keep a settings screen company would only make them harder to find.
//
// The privacy policy is in here because Google Play requires every app to show it inside the app and
// not only in the store. It is a link and not a copy, so there is one policy and it cannot fall
// behind. The browser fetches it; this app still has no way to reach the network.
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onChangePin: () -> Unit,
    onOpenLicences: () -> Unit,
    pinChanged: Boolean,
    onPinChangedShown: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val lockTimeout by viewModel.lockTimeout.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(pinChanged) {
        if (pinChanged) {
            snackbarHostState.showSnackbar("PIN changed. Use the new one from now on.")
            // After, not before: this effect is keyed on the flag, so clearing it first would
            // cancel the message.
            onPinChangedShown()
        }
    }

    SettingsContent(
        lockTimeout = lockTimeout,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onChangePin = onChangePin,
        onLockTimeoutChosen = viewModel::onLockTimeoutChosen,
        onOpenPrivacyPolicy = {
            try {
                uriHandler.openUri(PRIVACY_POLICY_URL)
            } catch (_: IllegalArgumentException) {
                // No browser on this phone. The address can still be read out or typed elsewhere.
                scope.launch { snackbarHostState.showSnackbar("Read it at $PRIVACY_POLICY_URL") }
            }
        },
        onOpenLicences = onOpenLicences,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    lockTimeout: LockTimeout,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onChangePin: () -> Unit,
    onLockTimeoutChosen: (LockTimeout) -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenLicences: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var choosingTimeout by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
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
                .verticalScroll(rememberScrollState())
                .padding(innerPadding),
        ) {
            SectionTitle("Security")
            SettingRow(
                title = "Change PIN",
                detail = "At least ${PinManager.MIN_PIN_LENGTH} digits",
                onClick = onChangePin,
            )
            SettingRow(
                title = "Lock the vault",
                detail = lockTimeout.label,
                onClick = { choosingTimeout = true },
            )
            SectionTitle("About")
            SettingRow(
                title = "Privacy policy",
                detail = "Opens in your browser",
                onClick = onOpenPrivacyPolicy,
            )
            SettingRow(
                title = "Open-source licences",
                detail = "The libraries this app is built with",
                onClick = onOpenLicences,
            )
        }
    }

    if (choosingTimeout) {
        LockTimeoutDialog(
            current = lockTimeout,
            onChosen = {
                onLockTimeoutChosen(it)
                choosingTimeout = false
            },
            onDismiss = { choosingTimeout = false },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun SettingRow(title: String, detail: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        // The list's own fill is a shade off the screen behind it, which reads as a stray band.
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    )
}

/** Tapping a choice makes it, because there is nothing here that could need a second thought. */
@Composable
private fun LockTimeoutDialog(
    current: LockTimeout,
    onChosen: (LockTimeout) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lock the vault") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "How long it stays open after you leave the app or the screen turns off.",
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Column(modifier = Modifier.selectableGroup()) {
                    LockTimeout.entries.forEach { timeout ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = timeout == current,
                                    role = Role.RadioButton,
                                    onClick = { onChosen(timeout) },
                                ),
                        ) {
                            // Null, so that the row is one thing to tap and one thing to announce.
                            RadioButton(selected = timeout == current, onClick = null)
                            Text(timeout.label, modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val LockTimeout.label: String
    get() = when (this) {
        LockTimeout.IMMEDIATELY -> "Immediately"
        LockTimeout.ONE_MINUTE -> "After 1 minute"
        LockTimeout.FIVE_MINUTES -> "After 5 minutes"
        LockTimeout.FIFTEEN_MINUTES -> "After 15 minutes"
    }

/** The live page. Its source is privacy/index.html, which is published separately. */
private const val PRIVACY_POLICY_URL = "https://vinay-shaw-007.github.io/vaultkeeper-privacy/"

@Preview(showBackground = true)
@Composable
private fun SettingsContentPreview() {
    VaultKeeperTheme {
        SettingsContent(
            lockTimeout = LockTimeout.DEFAULT,
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onChangePin = {},
            onLockTimeoutChosen = {},
            onOpenPrivacyPolicy = {},
            onOpenLicences = {},
        )
    }
}
