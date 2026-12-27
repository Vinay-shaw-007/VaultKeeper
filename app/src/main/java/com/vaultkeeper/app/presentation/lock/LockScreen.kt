package com.vaultkeeper.app.presentation.lock

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.presentation.components.PinDots
import com.vaultkeeper.app.presentation.components.PinPad
import com.vaultkeeper.app.security.BiometricResult
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: The gate every session passes through, which is why it replaces the vault screens rather
// than being a dialog over them -- a dialog leaves the credential list composed behind it, where an
// accessibility service can still read it.
//
// It does not navigate anywhere. A correct PIN opens VaultSession, and MainActivity shows the vault
// because the session is open. onAuthenticated is for AutofillUnlockActivity, which has an answer to
// send once the vault opens and so needs to be told.
//
// The entered digits live here, in `remember`, and are handed to the ViewModel only as a call
// argument. Two deliberate consequences: the raw PIN is never a ViewModel field, and `remember`
// rather than `rememberSaveable` means it is never written into saved instance state, which the
// system persists to disk and can restore after the process is killed. A saveable PIN would be a
// plaintext PIN on disk.
@Composable
fun LockScreen(
    modifier: Modifier = Modifier,
    onAuthenticated: () -> Unit = {},
    viewModel: LockViewModel = hiltViewModel(),
) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }

    // A FragmentActivity is what androidx.biometric requires; every public BiometricPrompt
    // constructor takes one. MainActivity is one for exactly this reason.
    val activity = LocalActivity.current as? FragmentActivity
    val biometricReady = activity != null && viewModel.biometricAvailability is BiometricResult.Success

    LaunchedEffect(Unit) {
        viewModel.navigationEvent.collect { onAuthenticated() }
    }

    // Prompt once per screen instance, not once per composition. rememberSaveable survives the
    // activity recreation a rotation causes, so turning the phone does not re-summon the prompt
    // on top of the PIN the user had already switched to.
    var promptShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(biometricReady) {
        if (biometricReady && !promptShown) {
            promptShown = true
            viewModel.authenticateWithBiometric(requireNotNull(activity))
        }
    }

    val lockedOut = authState as? AuthState.LockedOut

    LockContent(
        enteredCount = pin.length,
        statusText = statusTextFor(authState, message),
        inputEnabled = lockedOut == null,
        confirmEnabled = pin.length >= PinManager.MIN_UNLOCK_PIN_LENGTH,
        biometricReady = biometricReady,
        onDigit = { digit ->
            if (pin.length < MAX_PIN_LENGTH) {
                viewModel.dismissMessage()
                pin += digit
            }
        },
        onBackspace = { pin = pin.dropLast(1) },
        onConfirm = {
            viewModel.submitPin(pin)
            // Cleared immediately: the next frame no longer holds the value in composition state.
            pin = ""
        },
        onUseBiometric = { activity?.let(viewModel::authenticateWithBiometric) },
        modifier = modifier,
    )
}

/** Stateless body, so the screen can be previewed and inspected without a Hilt graph. */
@Composable
private fun LockContent(
    enteredCount: Int,
    statusText: String?,
    inputEnabled: Boolean,
    confirmEnabled: Boolean,
    biometricReady: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    onUseBiometric: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // These two screens have no Scaffold of their own, so they inset themselves.
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "VaultKeeper", style = MaterialTheme.typography.headlineMedium)
        Text(
            text = "Enter your PIN to unlock",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )

        // Deliberately the creation policy rather than MIN_UNLOCK_PIN_LENGTH, even though the
        // confirm gate below uses the floor. The dots are the only thing on this screen that says
        // how long a PIN is meant to be, so showing four to someone who just created six reads as
        // the app having forgotten. The gate stays lower so a vault created under an older, lower
        // minimum can still be opened -- see PinManager for why those are different questions.
        PinDots(
            enteredCount = enteredCount,
            modifier = Modifier.padding(vertical = 32.dp),
        )

        // Fixed-height slot so the keypad does not jump up and down as messages come and go.
        Column(
            modifier = Modifier.height(48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (statusText != null) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }

        PinPad(
            onDigit = onDigit,
            onBackspace = onBackspace,
            onConfirm = onConfirm,
            enabled = inputEnabled,
            confirmEnabled = confirmEnabled,
        )

        if (biometricReady) {
            TextButton(
                onClick = onUseBiometric,
                enabled = inputEnabled,
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Text("Use Biometric")
            }
        }
    }
}

private fun statusTextFor(authState: AuthState, message: String?): String? = when (authState) {
    is AuthState.LockedOut ->
        "Too many attempts. ${LockViewModel.MAX_ATTEMPTS} wrong PINs entered. " +
            "Try again in ${authState.remainingSeconds}s."

    is AuthState.Failed -> {
        val remaining = LockViewModel.MAX_ATTEMPTS - authState.attempts
        "Incorrect PIN. $remaining ${if (remaining == 1) "attempt" else "attempts"} remaining."
    }

    AuthState.Idle, AuthState.Authenticated -> message
}

private const val MAX_PIN_LENGTH = 12

@Preview(showBackground = true)
@Composable
private fun LockContentPreview() {
    VaultKeeperTheme {
        LockContent(
            enteredCount = 3,
            statusText = null,
            inputEnabled = true,
            confirmEnabled = false,
            biometricReady = true,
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
            statusText = statusTextFor(AuthState.LockedOut(remainingSeconds = 27), null),
            inputEnabled = false,
            confirmEnabled = false,
            biometricReady = true,
            onDigit = {},
            onBackspace = {},
            onConfirm = {},
            onUseBiometric = {},
        )
    }
}
