package com.vaultkeeper.app.presentation.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Typing a PIN that does not exist yet, twice: when the vault is made, and when its PIN is
// changed. A typo here is worse than one on the lock screen, because it becomes the PIN, so both
// places have to ask for it again and neither may have its own idea of how long is long enough.
//
// The two-entry flow lives in the composable rather than a ViewModel so the first PIN is held in
// `remember` only: not in a ViewModel field, and not in rememberSaveable, which the framework would
// write into saved instance state and persist to disk.
@Composable
internal fun NewPinEntry(
    title: String,
    subtitle: String,
    savingText: String,
    saving: Boolean,
    /** Why the last attempt was not saved. It has to pass through null before it can be shown again. */
    failure: String?,
    onSave: (String) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    var firstEntry by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun startOver(because: String) {
        error = because
        firstEntry = ""
        pin = ""
        confirming = false
    }

    LaunchedEffect(failure) { failure?.let(::startOver) }

    PinScreenLayout(
        title = if (confirming) "Confirm your PIN" else title,
        subtitle = if (confirming) "Enter it once more to be sure" else subtitle,
        enteredCount = pin.length,
        status = when {
            saving -> PinStatus.checking(savingText)
            else -> error?.let { PinStatus(it, isError = true) }
        },
        keysEnabled = !saving,
        confirmEnabled = pin.length >= PinManager.MIN_PIN_LENGTH,
        onDigit = { digit ->
            if (pin.length < PinManager.MAX_PIN_LENGTH) {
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

                pin == firstEntry -> onSave(pin)

                // Back to the first step, because a mismatch gives no hint about which of the two
                // entries was the typo.
                else -> startOver("PINs do not match. Try again.")
            }
        },
        modifier = modifier,
        footer = footer,
    )
}

@Preview(showBackground = true)
@Composable
private fun NewPinEntryPreview() {
    VaultKeeperTheme {
        NewPinEntry(
            title = "Create a PIN",
            subtitle = "At least 6 digits.",
            savingText = "Creating your vault…",
            saving = false,
            failure = null,
            onSave = {},
        )
    }
}
