package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Every Phase 1 destination renders through this one composable, so replacing a placeholder
// with a real screen is a deletion at the call site rather than an edit to five near-identical Box
// bodies. It takes a Modifier parameter and applies it first, following the Compose convention that
// the caller owns layout (padding, size) and the component owns content — the reason a screen can
// be dropped into a Scaffold and correctly inherit its inset padding without being rewritten.
@Composable
fun PlaceholderScreen(
    route: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Screen: $route",
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceholderScreenPreview() {
    VaultKeeperTheme {
        PlaceholderScreen(route = "list")
    }
}
