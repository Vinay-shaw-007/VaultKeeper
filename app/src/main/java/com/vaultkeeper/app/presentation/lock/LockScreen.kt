package com.vaultkeeper.app.presentation.lock

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed

// LEARN: The gate every session passes through, which is why it replaces the vault screens rather
// than being a dialog over them -- a dialog leaves the credential list composed behind it, where an
// accessibility service can still read it.
//
// It does not navigate anywhere and tells nobody when it succeeds. A correct PIN opens VaultSession,
// and both of the activities that show this screen replace it because the session is open.
@Composable
fun LockScreen(
    modifier: Modifier = Modifier,
    viewModel: LockViewModel = hiltViewModel(),
) {
    val gate = viewModel.gate
    val activity = LocalActivity.current as? FragmentActivity
    val biometricReady = activity != null && gate.biometricReady

    // Prompt once per screen instance, not once per composition. rememberSaveable survives the
    // activity recreation a rotation causes, so turning the phone does not re-summon the prompt
    // on top of the PIN the user had already switched to.
    //
    // And only once somebody is looking. A vault set to lock immediately does so while the app is
    // still leaving the screen, so this can be composed on the way out. Android refuses to show a
    // prompt then, and the one chance would be spent before the user came back.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var promptShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(biometricReady) {
        if (biometricReady && !promptShown) {
            lifecycle.withResumed {
                promptShown = true
                gate.useBiometric(requireNotNull(activity))
            }
        }
    }

    CurrentPinEntry(
        title = "VaultKeeper",
        subtitle = "Enter your PIN to unlock",
        gate = gate,
        onSubmit = { gate.submitPin(it) },
        onUseBiometric = { gate.useBiometric(it) },
        modifier = modifier,
    )
}
