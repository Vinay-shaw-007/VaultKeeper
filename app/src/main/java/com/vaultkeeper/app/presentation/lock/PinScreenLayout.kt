package com.vaultkeeper.app.presentation.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.presentation.components.PinDots
import com.vaultkeeper.app.presentation.components.PinPad
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.presentation.components.PinStatusLine

// LEARN: The shape shared by "enter your PIN" and "create a PIN". One layout because they have the
// same problem: a title, dots, a message and four rows of keys are about 550 dp tall, and a phone
// on its side has less than 400. The bottom rows, with 0 and Confirm in them, used to be off the
// screen with no way to scroll to them, so the vault could not be opened without turning the phone.
//
// Wide and short puts the text beside the keys. Anything else stacks them. Either way the keys
// shrink before anything has to scroll, and both halves can scroll if the font is large enough to
// need it.
@Composable
internal fun PinScreenLayout(
    title: String,
    subtitle: String,
    enteredCount: Int,
    status: PinStatus?,
    keysEnabled: Boolean,
    confirmEnabled: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // These screens have no Scaffold of their own, so they inset themselves. safeDrawing
            // rather than systemBars, because on its side a phone has its camera at one end.
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 32.dp),
    ) {
        val height = maxHeight

        val keys: @Composable (Dp) -> Unit = { keyHeight ->
            PinPad(
                onDigit = onDigit,
                onBackspace = onBackspace,
                onConfirm = onConfirm,
                enabled = keysEnabled,
                confirmEnabled = confirmEnabled,
                keyHeight = keyHeight,
            )
        }

        if (maxWidth >= SIDE_BY_SIDE_MIN_WIDTH && height < SIDE_BY_SIDE_MAX_HEIGHT) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Pane(height, Modifier.weight(1f)) {
                    Heading(title, subtitle)
                    PinDots(enteredCount, Modifier.padding(top = 24.dp, bottom = 8.dp))
                    PinStatusLine(status)
                    footer()
                }
                Pane(height, Modifier.weight(1f)) { keys(keyHeight(height - PAD_MARGIN)) }
            }
        } else {
            Pane(height, Modifier.fillMaxWidth()) {
                Heading(title, subtitle)
                PinDots(enteredCount, Modifier.padding(vertical = 32.dp))
                PinStatusLine(status)
                keys(keyHeight(height - TEXT_HEIGHT))
                footer()
            }
        }
    }
}

/** Centred while it fits in [height], and scrollable when it does not. */
@Composable
private fun Pane(height: Dp, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .heightIn(min = height),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}

@Composable
private fun Heading(title: String, subtitle: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics {
            heading()
            // For the one title that changes under the reader: "Create a PIN" to "Confirm your PIN".
            liveRegion = LiveRegionMode.Polite
        },
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Four rows and three gaps in [available], but never too small to hit or silly to look at. */
private fun keyHeight(available: Dp): Dp = ((available - 36.dp) / 4).coerceIn(48.dp, 64.dp)

private val SIDE_BY_SIDE_MIN_WIDTH = 480.dp
private val SIDE_BY_SIDE_MAX_HEIGHT = 600.dp

/** Kept clear above and below the keys when they have a column to themselves. */
private val PAD_MARGIN = 16.dp

/** Roughly what everything except the keys needs when it is all in one column. */
private val TEXT_HEIGHT = 270.dp
