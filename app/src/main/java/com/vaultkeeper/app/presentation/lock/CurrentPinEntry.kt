package com.vaultkeeper.app.presentation.lock

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: A full screen asking for the PIN the vault already has: the lock screen, and the first step
// of changing the PIN. NewPinEntry is the other half, for a PIN that does not exist yet. The two are
// apart because their rules are opposite: this one accepts a short PIN and can start a lockout, that
// one enforces a length and cannot be wrong.
//
// The entered digits live here, in `remember`, and leave only as a call argument. Two deliberate
// consequences: the raw PIN is never a ViewModel field, and `remember` rather than
// `rememberSaveable` means it is never written into saved instance state, which the system persists
// to disk and can restore after the process is killed. A saveable PIN would be a plaintext PIN on
// disk.
//
// What the caller does with them is its own business, so both ways in are handed over rather than
// called on the gate here. Whoever acts on the answer must be the one who asked the question.
@Composable
internal fun CurrentPinEntry(
    title: String,
    subtitle: String,
    gate: UnlockGate,
    onSubmit: (String) -> Unit,
    onUseBiometric: (FragmentActivity) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    val ui by gate.ui.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }
    // How long the PIN being checked was, so the dots can stay filled after the digits are gone.
    var submittedLength by remember { mutableIntStateOf(0) }

    // A FragmentActivity is what androidx.biometric requires; every public BiometricPrompt
    // constructor takes one. MainActivity is one for exactly this reason.
    val activity = LocalActivity.current as? FragmentActivity

    CurrentPinContent(
        title = title,
        subtitle = subtitle,
        enteredCount = if (ui.checking) submittedLength else pin.length,
        status = ui.status,
        keysEnabled = ui.keysEnabled,
        confirmEnabled = pin.length >= PinManager.MIN_UNLOCK_PIN_LENGTH,
        biometricReady = activity != null && gate.biometricReady,
        biometricEnabled = !ui.checking,
        onDigit = { digit ->
            if (pin.length < PinManager.MAX_PIN_LENGTH) {
                gate.dismissError()
                pin += digit
            }
        },
        onBackspace = { pin = pin.dropLast(1) },
        onConfirm = {
            submittedLength = pin.length
            onSubmit(pin)
            // Cleared immediately: the next frame no longer holds the value in composition state.
            pin = ""
        },
        onUseBiometric = { activity?.let(onUseBiometric) },
        modifier = modifier,
        footer = footer,
    )
}

/** Stateless body, so the screen can be previewed and inspected without a Hilt graph. */
@Composable
private fun CurrentPinContent(
    title: String,
    subtitle: String,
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
    footer: @Composable () -> Unit = {},
) {
    // The dots show the creation policy rather than MIN_UNLOCK_PIN_LENGTH, even though the confirm
    // gate uses the floor. They are the only thing on this screen that says how long a PIN is meant
    // to be, so showing four to someone who just created six reads as the app having forgotten. The
    // gate stays lower so a vault created under an older, lower minimum can still be opened -- see
    // PinManager for why those are different questions.
    PinScreenLayout(
        title = title,
        subtitle = subtitle,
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
            footer()
        },
    )
}

@Preview(showBackground = true)
@Preview(showBackground = true, name = "On its side", widthDp = 800, heightDp = 360)
@Composable
private fun CurrentPinContentPreview() {
    VaultKeeperTheme {
        CurrentPinContent(
            title = "VaultKeeper",
            subtitle = "Enter your PIN to unlock",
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
private fun CurrentPinContentLockedOutPreview() {
    VaultKeeperTheme {
        CurrentPinContent(
            title = "VaultKeeper",
            subtitle = "Enter your PIN to unlock",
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
