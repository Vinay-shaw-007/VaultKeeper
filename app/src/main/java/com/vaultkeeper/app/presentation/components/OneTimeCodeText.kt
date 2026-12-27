package com.vaultkeeper.app.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

// LEARN: One-time codes are worked out from the clock, so what shows one has to be told when the
// clock moves. This ticks at the start of each second and not a second after the last tick, or the
// number on screen would drift behind the one the site expects.
@Composable
fun rememberSecondTicker(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        delay(MILLIS_PER_SECOND - System.currentTimeMillis() % MILLIS_PER_SECOND)
        value = System.currentTimeMillis()
    }
}

/** "123456" as "123 456", which is easier to carry over to another screen. */
fun spacedCode(code: String): String = code.chunked((code.length + 1) / 2).joinToString(" ")

private const val MILLIS_PER_SECOND = 1_000L
