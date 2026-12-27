package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// LEARN: The line under the PIN dots, shared by every screen with a keypad so that a wrong PIN is
// worded, coloured and spoken the same way on all of them.
//
// What it says and what it speaks are two different strings because of the countdown. A screen
// reader announces this line whenever it changes, and the text changes every second: read out in
// full, a five-minute wait would be 300 interruptions. The spoken version changes once a minute.
data class PinStatus(
    val text: String,
    val isError: Boolean = false,
    val busy: Boolean = false,
    val spoken: String = text,
) {
    companion object {
        fun checking(text: String = "Unlocking…") = PinStatus(text, busy = true)

        fun wrongPin(attemptsLeft: Int) = PinStatus(
            text = "Incorrect PIN. $attemptsLeft ${if (attemptsLeft == 1) "attempt" else "attempts"} left.",
            isError = true,
        )

        fun lockedOut(remainingSeconds: Int): PinStatus {
            val minutes = remainingSeconds / 60
            val seconds = remainingSeconds % 60
            // Rounded up, so that it never promises an end that is not there yet.
            val spokenMinutes = minutes + if (seconds > 0) 1 else 0
            return PinStatus(
                text = "Too many wrong PINs. Try again in " +
                    if (minutes > 0) "${minutes}m ${seconds}s." else "${seconds}s.",
                isError = true,
                spoken = "Too many wrong PINs. Try again in " + when {
                    remainingSeconds < 60 -> "less than a minute."
                    spokenMinutes == 1 -> "1 minute."
                    else -> "$spokenMinutes minutes."
                },
            )
        }
    }
}

/** Always takes up its space, so the keypad does not jump as messages come and go. */
@Composable
fun PinStatusLine(status: PinStatus?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            // On the row and not on the text inside it. The row is always there, and a screen reader
            // only announces a change to something it has already seen.
            .clearAndSetSemantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = status?.spoken.orEmpty()
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status == null) return@Row
        if (status.busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        Text(
            text = status.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (status.isError) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
        )
    }
}
