package com.vaultkeeper.app.presentation.lock

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vaultkeeper.app.presentation.components.PlaceholderScreen

// LEARN: The gate every session passes through, which is why it is the NavHost start destination
// rather than a dialog over the list — a dialog leaves the credential list composed and screenshot-
// able behind it. In Phase 3 this screen owns biometric-then-PIN fallback and the failed-attempt
// lockout, taking a hiltViewModel() that talks to BiometricAuthenticator and KeystoreManager.
@Composable
fun LockScreen(
    modifier: Modifier = Modifier,
) {
    // TODO(Phase 3): unlock UI, biometric prompt, PIN fallback, attempt throttling.
    PlaceholderScreen(route = "lock", modifier = modifier)
}
