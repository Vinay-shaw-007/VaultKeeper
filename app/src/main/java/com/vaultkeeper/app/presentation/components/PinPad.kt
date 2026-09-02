package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: A hand-built keypad rather than a TextField with keyboardType = NumberPassword, because a
// PIN entered through the system keyboard passes through whichever IME the user has installed --
// third-party keyboards are ordinary apps that see every keystroke, and they buffer text for
// autocorrect and clipboard suggestions. A vault PIN should never enter that pipeline at all. The
// same choice also removes the whole class of bugs where the soft keyboard resizes the window or
// covers the very field it is filling.
//
// Both lock screens draw the same pad, so the component takes callbacks and an `enabled` flag and
// owns no state -- the entered digits live in the calling screen, never in a ViewModel.

/**
 * Masked display of how many digits have been entered.
 *
 * Shows placeholders up to [minLength] so an empty pad still communicates the expected length, and
 * grows past it if the user types a longer PIN.
 */
@Composable
fun PinDots(
    enteredCount: Int,
    modifier: Modifier = Modifier,
    minLength: Int = PinManager.MIN_PIN_LENGTH,
) {
    val total = maxOf(minLength, enteredCount)
    Row(
        modifier = modifier.clearAndSetSemantics {
            // Announce the count, never the digits -- and do not let the individual dots be read
            // out one by one as the user types.
            contentDescription = "$enteredCount of $total digits entered"
        },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { index ->
            Dot(filled = index < enteredCount)
        }
    }
}

@Composable
private fun Dot(filled: Boolean) {
    Box(
        modifier = Modifier
            .size(if (filled) 14.dp else 10.dp)
            .background(
                color = if (filled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = CircleShape,
            ),
    )
}

/**
 * The 3x4 grid: digits 1-9, then backspace, 0 and confirm.
 *
 * [enabled] false greys out and disables every key at once, which is how the lockout blocks input
 * without the screen having to reason about individual buttons.
 */
@Composable
fun PinPad(
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    confirmEnabled: Boolean = true,
) {
    Column(
        modifier = modifier.widthIn(max = 320.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { digit ->
                    PadKey(
                        label = digit.toString(),
                        enabled = enabled,
                        onClick = { onDigit(digit) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadKey(
                label = "⌫",
                description = "Backspace",
                enabled = enabled,
                onClick = onBackspace,
                modifier = Modifier.weight(1f),
            )
            PadKey(
                label = "0",
                enabled = enabled,
                onClick = { onDigit('0') },
                modifier = Modifier.weight(1f),
            )
            PadKey(
                label = "✓",
                description = "Confirm",
                enabled = enabled && confirmEnabled,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PadKey(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(64.dp)
            // The glyph keys would otherwise be read out as their raw character.
            .then(
                if (description == null) {
                    Modifier
                } else {
                    Modifier.clearAndSetSemantics { contentDescription = description }
                },
            ),
    ) {
        Text(text = label, style = MaterialTheme.typography.headlineSmall)
    }
}

@Preview(showBackground = true)
@Composable
private fun PinPadPreview() {
    VaultKeeperTheme {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            PinDots(enteredCount = 2)
            PinPad(onDigit = {}, onBackspace = {}, onConfirm = {})
        }
    }
}
