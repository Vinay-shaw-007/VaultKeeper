package com.vaultkeeper.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.vaultkeeper.app.presentation.backup.VaultBackupScreen
import com.vaultkeeper.app.presentation.group.GroupListScreen
import com.vaultkeeper.app.presentation.credential.detail.CredentialDetailScreen
import com.vaultkeeper.app.presentation.credential.form.CredentialFormScreen
import com.vaultkeeper.app.presentation.credential.list.CredentialListScreen
import com.vaultkeeper.app.presentation.lock.LockScreen
import com.vaultkeeper.app.presentation.lock.SetPinScreen
import com.vaultkeeper.app.presentation.onboarding.OnboardingScreen

// LEARN: The whole navigation graph in one file, so the set of reachable destinations is auditable
// at a glance — for a password manager that matters, since "can this screen be reached before the
// vault is unlocked?" is a security question, not a UX one. Argument types are declared
// (NavType.LongType) rather than left as strings so a malformed deep link is rejected by the
// navigation library instead of by a parse crash inside a screen. Screens receive plain values,
// never NavBackStackEntry, which keeps them previewable and testable.
//
// LEARN: What popUpTo(LOCK) { inclusive = true } does, and why omitting it would be a security bug
// rather than a UX wrinkle. navigate() normally *pushes*: the lock screen would stay on the back
// stack underneath the credential list. popUpTo names a destination to pop back to before landing
// on the new one, and inclusive = true pops that destination as well — so lock is destroyed and
// list becomes the only entry. Skip it and the back gesture from the list returns to a lock screen
// which is now behind the unlocked content, and — worse — pressing back from *there* would either
// exit to the launcher with the unlocked list still on the stack, or in a future phase let the user
// walk backwards into vault screens without re-authenticating. The same reasoning applies to
// SET_PIN: once a PIN exists, its creation screen must be unreachable, which is the graph-level
// half of "SetPinScreen appears only once" (MainActivity's isPinSet() check is the other half).
// ONBOARDING is the one destination that sits ahead of the lock, and the only one that may: it is
// composed before a key exists, so there is nothing behind it to protect.
@Composable
fun VaultKeeperNavHost(
    navController: NavHostController,
    startDestination: String,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        composable(VaultRoute.ONBOARDING) {
            OnboardingScreen(
                // Both Skip and the final CTA land here, and both pop onboarding inclusively for
                // the same reason SET_PIN and LOCK do: a first-run explainer left on the back
                // stack means the back gesture from PIN creation walks into it, and the user is
                // then swiping through five pages to get back to a screen they had already
                // reached. It has no second life -- once a PIN exists nothing routes here again.
                onFinished = {
                    navController.navigate(VaultRoute.SET_PIN) {
                        popUpTo(VaultRoute.ONBOARDING) { inclusive = true }
                    }
                },
            )
        }
        composable(VaultRoute.SET_PIN) {
            SetPinScreen(
                onPinSet = {
                    navController.navigate(VaultRoute.LOCK) {
                        popUpTo(VaultRoute.SET_PIN) { inclusive = true }
                    }
                },
            )
        }
        composable(VaultRoute.LOCK) {
            LockScreen(
                onAuthenticated = {
                    navController.navigate(VaultRoute.LIST) {
                        popUpTo(VaultRoute.LOCK) { inclusive = true }
                    }
                },
            )
        }
        composable(VaultRoute.LIST) {
            CredentialListScreen(
                onAddCredential = { navController.navigate(VaultRoute.ADD) },
                onOpenCredential = { id -> navController.navigate(VaultRoute.detail(id)) },
                onOpenBackup = { navController.navigate(VaultRoute.BACKUP) },
                onOpenGroups = { navController.navigate(VaultRoute.GROUPS) },
            )
        }

        composable(VaultRoute.GROUPS) {
            GroupListScreen(onBack = { navController.popBackStack() })
        }
        composable(VaultRoute.BACKUP) {
            VaultBackupScreen(onBack = { navController.popBackStack() })
        }
        composable(VaultRoute.ADD) {
            CredentialFormScreen(
                credentialId = null,
                onDone = { navController.popBackStack() },
            )
        }
        composable(
            route = VaultRoute.EDIT,
            arguments = listOf(navArgument(VaultRoute.ARG_ID) { type = NavType.LongType }),
        ) { backStackEntry ->
            CredentialFormScreen(
                credentialId = backStackEntry.arguments?.getLong(VaultRoute.ARG_ID),
                onDone = { navController.popBackStack() },
            )
        }
        composable(
            route = VaultRoute.DETAIL,
            arguments = listOf(navArgument(VaultRoute.ARG_ID) { type = NavType.LongType }),
        ) { backStackEntry ->
            CredentialDetailScreen(
                credentialId = backStackEntry.arguments?.getLong(VaultRoute.ARG_ID),
                onBack = { navController.popBackStack() },
                onEdit = { id -> navController.navigate(VaultRoute.edit(id)) },
            )
        }
    }
}
