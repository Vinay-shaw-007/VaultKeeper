package com.vaultkeeper.app.presentation.lock

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vaultkeeper.app.presentation.components.PlaceholderScreen

// LEARN: First-run PIN creation, separate from LockScreen because the two have opposite trust
// assumptions: this one runs before a vault key exists and must create it, while LockScreen runs
// against an existing key and must never create one. Merging them risks a bug where a failed unlock
// silently re-initialises the vault — which would look like data loss to the user.
// Intentionally not wired into VaultKeeperNavHost yet; it needs the has-vault-key check first.
@Composable
fun PinSetupScreen(
    modifier: Modifier = Modifier,
) {
    // TODO(Phase 3): PIN entry + confirmation, strength rules, key creation via KeystoreManager.
    PlaceholderScreen(route = "pin-setup", modifier = modifier)
}
