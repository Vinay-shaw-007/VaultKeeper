package com.vaultkeeper.app.presentation.credential

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vaultkeeper.app.presentation.components.PlaceholderScreen

// LEARN: One composable serves both the add and edit routes, keyed by a nullable id: the fields,
// validation, and save affordance are identical, and only the initial state and the use-case called
// on save differ. Two screens would mean two places to update every time the credential model gains
// a field. The id arrives as a plain Long? rather than a NavBackStackEntry so this screen can be
// rendered in a @Preview and in a UI test without a navigation graph.
@Composable
fun CredentialFormScreen(
    credentialId: Long?,
    modifier: Modifier = Modifier,
) {
    // TODO(Phase 2): form state, field validation, save via Add/EditCredentialUseCase.
    PlaceholderScreen(
        route = if (credentialId == null) "add" else "edit/$credentialId",
        modifier = modifier,
    )
}
