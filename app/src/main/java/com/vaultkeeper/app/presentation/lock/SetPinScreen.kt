package com.vaultkeeper.app.presentation.lock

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.presentation.components.PinDots
import com.vaultkeeper.app.presentation.components.PinPad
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
        inputEnabled = !saving,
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
    inputEnabled: Boolean,
    confirmEnabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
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
        Text(
            text = if (confirming) "Confirm your PIN" else "Create a PIN",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = if (confirming) {
                "Enter it once more to be sure"
            } else {
                "At least ${PinManager.MIN_PIN_LENGTH} digits. It unlocks the vault if biometrics " +
                    "are unavailable."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )

        PinDots(
            enteredCount = enteredCount,
            modifier = Modifier.padding(vertical = 32.dp),
        )

        Column(
            modifier = Modifier.height(48.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (error != null) {
                Text(
                    text = error,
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
    }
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
            inputEnabled = true,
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
            inputEnabled = true,
            confirmEnabled = false,
            onDigit = {},
            onBackspace = {},
            onConfirm = {},
        )
    }
}
