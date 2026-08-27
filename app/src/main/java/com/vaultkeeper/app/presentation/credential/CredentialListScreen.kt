package com.vaultkeeper.app.presentation.credential

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vaultkeeper.app.presentation.components.PlaceholderScreen

// LEARN: The vault's home screen. In Phase 2 it collects a StateFlow from a hiltViewModel() using
// collectAsStateWithLifecycle, so the list stops collecting when the app backgrounds — which for
// this app is a security property, not just a battery one: a stopped collector means no decrypted
// rows are being refreshed into memory behind a lock screen or in the recents thumbnail.
@Composable
fun CredentialListScreen(
    modifier: Modifier = Modifier,
) {
    // TODO(Phase 2): observe credentials + search query from a hiltViewModel(), render a LazyColumn.
    PlaceholderScreen(route = "list", modifier = modifier)
}
