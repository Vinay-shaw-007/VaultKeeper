package com.vaultkeeper.app.presentation.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: First-run PIN creation, separate from LockScreen because the two have opposite trust
// assumptions: this one runs before a PIN exists and must create one, while LockScreen runs against
// an existing PIN and must never create one. Merging them risks a bug where a failed unlock quietly
// re-initialises the credential -- which is indistinguishable from an attacker setting their own.
//
// The two-entry flow lives in the composable rather than the ViewModel so the first PIN is held in
// `remember` only: not in a ViewModel field, and not in rememberSaveable, which the framework would
// write into saved instance state and persist to disk.
//
// There is no "done" callback. Creating the vault also opens it, so the vault screens replace this
// one; asking for the PIN a third time, seconds after it was typed twice, proved nothing.
@Composable
fun SetPinScreen(
    modifier: Modifier = Modifier,
    viewModel: SetPinViewModel = hiltViewModel(),
) {
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    var firstEntry by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    SetPinContent(
        confirming = confirming,
        enteredCount = pin.length,
        error = error,
        saving = saving,
        confirmEnabled = pin.length >= PinManager.MIN_PIN_LENGTH,
        onDigit = { digit ->
            if (pin.length < MAX_PIN_LENGTH) {
                error = null
                pin += digit
            }
        },
        onBackspace = { pin = pin.dropLast(1) },
        onConfirm = {
            when {
                !confirming -> {
                    firstEntry = pin
                    pin = ""
                    confirming = true
                }

                pin == firstEntry -> viewModel.savePin(pin)

                else -> {
                    // Both fields cleared, back to the first step -- a mismatch gives no hint about
                    // which of the two entries was the typo.
                    error = "PINs do not match. Try again."
                    firstEntry = ""
                    pin = ""
                    confirming = false
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun SetPinContent(
    confirming: Boolean,
    enteredCount: Int,
    error: String?,
    saving: Boolean,
    confirmEnabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PinScreenLayout(
        title = if (confirming) "Confirm your PIN" else "Create a PIN",
        subtitle = if (confirming) {
            "Enter it once more to be sure"
        } else {
            "At least ${PinManager.MIN_PIN_LENGTH} digits. It unlocks the vault if biometrics " +
                "are unavailable."
        },
        enteredCount = enteredCount,
        status = when {
            saving -> PinStatus.checking("Creating your vault…")
            error != null -> PinStatus(error, isError = true)
            else -> null
        },
        keysEnabled = !saving,
        confirmEnabled = confirmEnabled,
        onDigit = onDigit,
        onBackspace = onBackspace,
        onConfirm = onConfirm,
        modifier = modifier,
    )
}

private const val MAX_PIN_LENGTH = 12

@Preview(showBackground = true)
@Composable
private fun SetPinContentPreview() {
    VaultKeeperTheme {
        SetPinContent(
            confirming = false,
            enteredCount = 2,
            error = null,
            saving = false,
            confirmEnabled = false,
            onDigit = {},
            onBackspace = {},
            onConfirm = {},
        )
    }
}

@Preview(showBackground = true, name = "Mismatch")
@Composable
private fun SetPinContentMismatchPreview() {
    VaultKeeperTheme {
        SetPinContent(
            confirming = false,
            enteredCount = 0,
            error = "PINs do not match. Try again.",
            saving = false,
            confirmEnabled = false,
            onDigit = {},
            onBackspace = {},
            onConfirm = {},
        )
    }
}
