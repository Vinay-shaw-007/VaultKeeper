package com.vaultkeeper.app.presentation.credential

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vaultkeeper.app.presentation.components.PlaceholderScreen

// LEARN: The read view, kept apart from the form because its risky operations are the ones the form
// never performs: reveal-password, copy-to-clipboard with an auto-expiring clip, and FLAG_SECURE to
// keep the plaintext out of screenshots and the recents thumbnail. Those belong to a screen that
// knows it is displaying secrets, not to a generic editor.
@Composable
fun CredentialDetailScreen(
    credentialId: Long?,
    modifier: Modifier = Modifier,
) {
    // TODO(Phase 2): load by id, reveal/hide password, expiring clipboard copy, FLAG_SECURE.
    PlaceholderScreen(route = "detail/$credentialId", modifier = modifier)
}
