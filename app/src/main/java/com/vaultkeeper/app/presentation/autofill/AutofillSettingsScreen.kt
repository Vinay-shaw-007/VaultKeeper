package com.vaultkeeper.app.presentation.autofill

import android.content.ActivityNotFoundException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.autofill.AutofillSetup
import com.vaultkeeper.app.autofill.ChromeAutofillState
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import kotlinx.coroutines.launch

// LEARN: Everything about filling in other apps, in one place. It used to be one entry in the menu
// that opened Android's own question and said "Autofill is on" afterwards. That was not the whole
// truth: in Chrome, where most people sign in to most things, it did nothing until a second switch
// in Chrome's settings had been found.
//
// Each row says what is the case now, read again every time the screen comes back to the front.
// Neither switch can be set from here. Android and Chrome both insist that the user does it.
@Composable
fun AutofillSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AutofillSettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val chrome by viewModel.chrome.collectAsStateWithLifecycle()
    val offerToSave by viewModel.offerToSave.collectAsStateWithLifecycle()
    var enabled by remember { mutableStateOf(AutofillSetup.isEnabled(context)) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LifecycleResumeEffect(Unit) {
        enabled = AutofillSetup.isEnabled(context)
        viewModel.refresh()
        onPauseOrDispose { }
    }

    AutofillSettingsContent(
        enabled = enabled,
        chrome = chrome,
        offerToSave = offerToSave,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onEnable = {
            try {
                context.startActivity(AutofillSetup.enableIntent(context))
            } catch (_: ActivityNotFoundException) {
                scope.launch {
                    snackbarHostState.showSnackbar("Search for \"autofill\" in your phone's settings.")
                }
            }
        },
        onOpenChrome = {
            try {
                context.startActivity(viewModel.chromeSettings)
            } catch (_: ActivityNotFoundException) {
                scope.launch { snackbarHostState.showSnackbar("Open Chrome and go to its settings.") }
            }
        },
        onOfferToSaveChange = viewModel::onOfferToSaveChange,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutofillSettingsContent(
    enabled: Boolean,
    chrome: ChromeAutofillState?,
    offerToSave: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onEnable: () -> Unit,
    onOpenChrome: () -> Unit,
    onOfferToSaveChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Autofill") },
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
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(innerPadding)) {
            ListItem(
                headlineContent = { Text("Fill in other apps") },
                supportingContent = {
                    Text(
                        if (enabled) {
                            "On. Tap a login box in another app and VaultKeeper appears beside it."
                        } else {
                            "Off. Tap to choose VaultKeeper as this phone's autofill service."
                        },
                    )
                },
                colors = transparent(),
                modifier = if (enabled) {
                    Modifier
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onEnable)
                },
            )

            // Nothing about Chrome until the first switch is on, because on its own the second one
            // does nothing.
            if (enabled) chrome?.let { ChromeRow(it, onOpenChrome) }

            if (enabled) {
                ListItem(
                    headlineContent = { Text("Offer to save logins") },
                    supportingContent = {
                        Text("When you sign in somewhere with a login that isn't in your vault.")
                    },
                    // Null, so that the row is one thing to tap and one thing to announce.
                    trailingContent = { Switch(checked = offerToSave, onCheckedChange = null) },
                    colors = transparent(),
                    modifier = Modifier.toggleable(
                        value = offerToSave,
                        role = Role.Switch,
                        onValueChange = onOfferToSaveChange,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ChromeRow(state: ChromeAutofillState, onOpenChrome: () -> Unit) {
    val explanation = when (state) {
        ChromeAutofillState.NOT_INSTALLED -> return
        ChromeAutofillState.ON -> "On."
        ChromeAutofillState.TOO_OLD ->
            "Your version of Chrome only fills in its own passwords. Update it, then come back here."
        ChromeAutofillState.OFF ->
            "Off. Chrome has a switch of its own. Tap to open its settings, then choose Autofill " +
                "services and \"Autofill using another service\". Chrome will restart."
    }
    ListItem(
        headlineContent = { Text("Fill in websites in Chrome") },
        supportingContent = { Text(explanation) },
        colors = transparent(),
        modifier = if (state == ChromeAutofillState.OFF) {
            Modifier.clickable(role = Role.Button, onClick = onOpenChrome)
        } else {
            Modifier
        },
    )
}

/** The list's own fill is a shade off the screen behind it, which reads as a stray band. */
@Composable
private fun transparent() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Preview(showBackground = true)
@Composable
private fun AutofillSettingsPreview() {
    VaultKeeperTheme {
        AutofillSettingsContent(
            enabled = true,
            chrome = ChromeAutofillState.OFF,
            offerToSave = true,
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onEnable = {},
            onOpenChrome = {},
            onOfferToSaveChange = {},
        )
    }
}
