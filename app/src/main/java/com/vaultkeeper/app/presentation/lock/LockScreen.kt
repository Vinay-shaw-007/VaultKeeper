package com.vaultkeeper.app.presentation.lock

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: The gate every session passes through, which is why it replaces the vault screens rather
// than being a dialog over them -- a dialog leaves the credential list composed behind it, where an
// accessibility service can still read it.
//
// It does not navigate anywhere and tells nobody when it succeeds. A correct PIN opens VaultSession,
// and both of the activities that show this screen replace it because the session is open.
//
// The entered digits live here, in `remember`, and are handed to the ViewModel only as a call
// argument. Two deliberate consequences: the raw PIN is never a ViewModel field, and `remember`
// rather than `rememberSaveable` means it is never written into saved instance state, which the
// system persists to disk and can restore after the process is killed. A saveable PIN would be a
// plaintext PIN on disk.
@Composable
fun LockScreen(
    modifier: Modifier = Modifier,
    viewModel: LockViewModel = hiltViewModel(),
) {
    val gate = viewModel.gate
    val ui by gate.ui.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }
    // How long the PIN being checked was, so the dots can stay filled after the digits are gone.
    var submittedLength by remember { mutableIntStateOf(0) }

    // A FragmentActivity is what androidx.biometric requires; every public BiometricPrompt
    // constructor takes one. MainActivity is one for exactly this reason.
    val activity = LocalActivity.current as? FragmentActivity
    val biometricReady = activity != null && gate.biometricReady

    // Prompt once per screen instance, not once per composition. rememberSaveable survives the
    // activity recreation a rotation causes, so turning the phone does not re-summon the prompt
    // on top of the PIN the user had already switched to.
    var promptShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(biometricReady) {
        if (biometricReady && !promptShown) {
            promptShown = true
            gate.useBiometric(requireNotNull(activity))
        }
    }

    LockContent(
        enteredCount = if (ui.checking) submittedLength else pin.length,
        status = ui.status,
        keysEnabled = ui.keysEnabled,
        confirmEnabled = pin.length >= PinManager.MIN_UNLOCK_PIN_LENGTH,
        biometricReady = biometricReady,
        biometricEnabled = !ui.checking,
        onDigit = { digit ->
            if (pin.length < MAX_PIN_LENGTH) {
                gate.dismissError()
                pin += digit
            }
        },
        onBackspace = { pin = pin.dropLast(1) },
        onConfirm = {
            submittedLength = pin.length
            gate.submitPin(pin)
            // Cleared immediately: the next frame no longer holds the value in composition state.
            pin = ""
        },
        onUseBiometric = { activity?.let { gate.useBiometric(it) } },
        modifier = modifier,
    )
}

/** Stateless body, so the screen can be previewed and inspected without a Hilt graph. */
@Composable
private fun LockContent(
    enteredCount: Int,
    status: PinStatus?,
    keysEnabled: Boolean,
    confirmEnabled: Boolean,
    biometricReady: Boolean,
    biometricEnabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    onUseBiometric: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The dots show the creation policy rather than MIN_UNLOCK_PIN_LENGTH, even though the confirm
    // gate uses the floor. They are the only thing on this screen that says how long a PIN is meant
    // to be, so showing four to someone who just created six reads as the app having forgotten. The
    // gate stays lower so a vault created under an older, lower minimum can still be opened -- see
    // PinManager for why those are different questions.
    PinScreenLayout(
        title = "VaultKeeper",
        subtitle = "Enter your PIN to unlock",
        enteredCount = enteredCount,
        status = status,
        keysEnabled = keysEnabled,
        confirmEnabled = confirmEnabled,
        onDigit = onDigit,
        onBackspace = onBackspace,
        onConfirm = onConfirm,
        modifier = modifier,
        footer = {
            if (biometricReady) {
                TextButton(
                    onClick = onUseBiometric,
                    enabled = biometricEnabled,
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Text("Use Biometric")
                }
            }
        },
    )
}

private const val MAX_PIN_LENGTH = 12

@Preview(showBackground = true)
@Preview(showBackground = true, name = "On its side", widthDp = 800, heightDp = 360)
@Composable
private fun LockContentPreview() {
    VaultKeeperTheme {
        LockContent(
            enteredCount = 3,
            status = null,
            keysEnabled = true,
            confirmEnabled = false,
            biometricReady = true,
            biometricEnabled = true,
            onDigit = {},
            onBackspace = {},
            onConfirm = {},
            onUseBiometric = {},
        )
    }
}

@Preview(showBackground = true, name = "Locked out")
@Composable
private fun LockContentLockedOutPreview() {
    VaultKeeperTheme {
        LockContent(
            enteredCount = 0,
            status = PinStatus.lockedOut(remainingSeconds = 270),
            keysEnabled = false,
            confirmEnabled = false,
            biometricReady = true,
            biometricEnabled = true,
            onDigit = {},
            onBackspace = {},
            onConfirm = {},
            onUseBiometric = {},
        )
    }
}
