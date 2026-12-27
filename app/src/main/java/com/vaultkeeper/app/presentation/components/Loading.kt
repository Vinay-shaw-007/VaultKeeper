package com.vaultkeeper.app.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: What a screen shows between opening and having its data. The first read after an unlock
// opens the encrypted database, which takes about half a second on a phone. Leaving that blank reads
// as a broken screen, and showing the empty state is worse: it tells someone with forty passwords
// that they have none.
//
// Grey shapes rather than a spinner, because the wait is short and its result is known. The shapes
// sit where the content will, so the content replaces them in place instead of a spinner blinking on
// and off in the middle of the screen.
//
// It fades in instead of appearing. Once the database is open a read takes a few milliseconds, and
// a loader at full strength for one frame would be a flicker of its own. The fade makes a short
// wait invisible and a long one visible, with no timer to tune.

/** Placeholder cards for a list. [lines] are the heights of the text lines in one real card. */
@Composable
fun LoadingCards(
    lines: List<Dp>,
    modifier: Modifier = Modifier,
    header: Boolean = false,
) {
    Column(
        modifier = modifier
            .loading()
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (header) Line(height = 38.dp, width = 0.3f)
        repeat(CARD_COUNT) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    lines.forEachIndexed { index, height ->
                        Line(height = height, width = WIDTHS[index % WIDTHS.size])
                    }
                }
            }
        }
    }
}

/** Placeholder label-and-value pairs, for a screen about one entry. */
@Composable
fun LoadingFields(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .loading()
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        repeat(FIELD_COUNT) { index ->
            Column {
                Line(height = 16.dp, width = 0.2f)
                Line(height = 28.dp, width = WIDTHS[index % WIDTHS.size])
            }
        }
    }
}

/** One placeholder line, for a value that is still being decrypted on a page that is already up. */
@Composable
fun LoadingLine(modifier: Modifier = Modifier) {
    Box(modifier = modifier.loading()) { Line(height = 28.dp, width = 0.4f) }
}

/** One bar, centred in the height of the text line it stands for. */
@Composable
private fun Line(height: Dp, width: Float) {
    Box(modifier = Modifier.height(height), contentAlignment = Alignment.CenterStart) {
        Box(
            modifier = Modifier
                .fillMaxWidth(width)
                .height(height.coerceAtMost(20.dp) * 0.6f)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)),
        )
    }
}

/**
 * Fades in, then pulses, and is announced once as "Loading" rather than as a set of empty shapes.
 *
 * Both values are read inside graphicsLayer, so the animation redraws without recomposing.
 */
@Composable
private fun Modifier.loading(): Modifier {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(APPEAR_MILLIS)) }
    val pulse by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 1f,
        targetValue = 0.5f,
        animationSpec = infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse),
        label = "pulse",
    )
    return this
        .graphicsLayer { alpha = appear.value * pulse }
        .clearAndSetSemantics { contentDescription = "Loading" }
}

private val WIDTHS = listOf(0.4f, 0.65f, 0.35f, 0.3f)
private const val CARD_COUNT = 5
private const val FIELD_COUNT = 4
private const val APPEAR_MILLIS = 200
private const val PULSE_MILLIS = 700

@Preview(showBackground = true)
@Composable
private fun LoadingCardsPreview() {
    VaultKeeperTheme { LoadingCards(lines = listOf(24.dp, 20.dp, 16.dp, 24.dp), header = true) }
}

@Preview(showBackground = true)
@Composable
private fun LoadingFieldsPreview() {
    VaultKeeperTheme { LoadingFields() }
}
