package com.vaultkeeper.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.vaultkeeper.app.presentation.credential.CredentialDetailScreen
import com.vaultkeeper.app.presentation.credential.CredentialFormScreen
import com.vaultkeeper.app.presentation.credential.CredentialListScreen
import com.vaultkeeper.app.presentation.lock.LockScreen

// LEARN: The whole navigation graph in one file, so the set of reachable destinations is auditable
// at a glance — for a password manager that matters, since "can this screen be reached before the
// vault is unlocked?" is a security question, not a UX one. Start destination is LOCK for the same
// reason. Argument types are declared (NavType.LongType) rather than left as strings so a malformed
// deep link is rejected by the navigation library instead of by a parse crash inside a screen.
// Screens receive plain values, never NavBackStackEntry, which keeps them previewable and testable.
@Composable
fun VaultKeeperNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = VaultRoute.LOCK,
        modifier = modifier,
    ) {
        composable(VaultRoute.LOCK) {
            LockScreen()
        }
        composable(VaultRoute.LIST) {
            CredentialListScreen()
        }
        composable(VaultRoute.ADD) {
            CredentialFormScreen(credentialId = null)
        }
        composable(
            route = VaultRoute.EDIT,
            arguments = listOf(navArgument(VaultRoute.ARG_ID) { type = NavType.LongType }),
        ) { backStackEntry ->
            CredentialFormScreen(credentialId = backStackEntry.arguments?.getLong(VaultRoute.ARG_ID))
        }
        composable(
            route = VaultRoute.DETAIL,
            arguments = listOf(navArgument(VaultRoute.ARG_ID) { type = NavType.LongType }),
        ) { backStackEntry ->
            CredentialDetailScreen(credentialId = backStackEntry.arguments?.getLong(VaultRoute.ARG_ID))
        }
    }
}
