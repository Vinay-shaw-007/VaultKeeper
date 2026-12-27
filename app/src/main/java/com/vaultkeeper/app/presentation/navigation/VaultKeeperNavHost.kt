package com.vaultkeeper.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vaultkeeper.app.presentation.audit.PasswordCheckScreen
import com.vaultkeeper.app.presentation.autofill.AutofillSettingsScreen
import com.vaultkeeper.app.presentation.backup.VaultBackupScreen
import com.vaultkeeper.app.presentation.credential.detail.CredentialDetailScreen
import com.vaultkeeper.app.presentation.credential.form.CredentialFormScreen
import com.vaultkeeper.app.presentation.credential.list.CredentialListScreen
import com.vaultkeeper.app.presentation.csv.CsvImportScreen
import com.vaultkeeper.app.presentation.group.GroupListScreen
import com.vaultkeeper.app.presentation.lock.LockScreen
import com.vaultkeeper.app.presentation.lock.SetPinScreen
import com.vaultkeeper.app.presentation.onboarding.OnboardingScreen
import com.vaultkeeper.app.presentation.settings.ChangePinScreen
import com.vaultkeeper.app.presentation.settings.LicencesScreen
import com.vaultkeeper.app.presentation.settings.SettingsScreen

// LEARN: Every destination in the app, in one file and two graphs: the screens that exist while the
// vault is locked, and the ones that exist while it is open. Which graph is on screen follows
// VaultSession and nothing else, so "can this screen be reached before the vault is unlocked?" --
// a security question, not a UX one -- is answered by which function it is listed in.
//
// This used to be one graph, with the lock screen as the first stop and popUpTo(inclusive) keeping
// it off the back stack afterwards. That made being unlocked a fact about navigation history,
// which only holds as long as nothing else edits the history, and Android does: when it kills a
// background process and the user returns, Navigation restores the stack as it was. That put the
// app on the credential list with the vault shut, and it crashed there. It also meant locking had
// no way to take a screen away, so nothing ever locked.
//
// LEARN: The vault's NavController is created out here, above the switch, and its graph is wrapped
// in a SaveableStateProvider. That is what lets locking be frequent without being annoying: the
// graph leaves the composition, so nothing of it is drawn or announced, but the back stack, scroll
// positions and ViewModels survive. Come back after two minutes, unlock, and the half-typed
// credential is still there. Remembered inside the branch instead, every lock would lose it.
@Composable
fun VaultKeeperNavHost(
    unlocked: Boolean,
    isPinSet: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val vaultNavController = rememberNavController()
    val vaultState = rememberSaveableStateHolder()

    if (unlocked) {
        vaultState.SaveableStateProvider(VAULT_STATE_KEY) {
            VaultGraph(vaultNavController, modifier)
        }
    } else {
        LockedGraph(isPinSet, modifier)
    }
}

// LEARN: The only screens that may be composed without an unlock, and they are safe there for a
// reason that does not depend on care: none of them can read the vault, because there is no
// passphrase in memory to read it with.
//
// Nothing here navigates *into* the vault. Creating a PIN and entering one both open the session,
// and the switch above does the rest.
//
// It gets a ViewModel store of its own, cleared each time the vault opens. Otherwise the next lock
// would find the previous LockViewModel, with whatever it last had to say about a PIN.
@Composable
private fun LockedGraph(isPinSet: () -> Boolean, modifier: Modifier = Modifier) {
    // Asked once per lock rather than once per launch: a vault created since then has a PIN now.
    //
    // The same single condition also chooses onboarding, which is why the first-run intro needs no
    // "already seen" flag of its own: a stored PIN is the record that onboarding happened, so the
    // two cannot disagree, and clearing app data correctly shows it again.
    val startDestination = remember {
        if (isPinSet()) VaultRoute.LOCK else VaultRoute.ONBOARDING
    }

    CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner()) {
        val navController = rememberNavController()
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = modifier,
        ) {
            composable(VaultRoute.ONBOARDING) {
                OnboardingScreen(
                    // Both Skip and the final CTA land here, and both pop onboarding inclusively: a
                    // first-run explainer left on the back stack means the back gesture from PIN
                    // creation walks into it, and the user is then swiping through five pages to
                    // get back to a screen they had already reached. It has no second life -- once
                    // a PIN exists nothing routes here again.
                    onFinished = {
                        navController.navigate(VaultRoute.SET_PIN) {
                            popUpTo(VaultRoute.ONBOARDING) { inclusive = true }
                        }
                    },
                )
            }
            composable(VaultRoute.SET_PIN) { SetPinScreen() }
            composable(VaultRoute.LOCK) { LockScreen() }
        }
    }
}

// LEARN: The screens behind the lock. Argument types are declared (NavType.LongType) rather than
// left as strings so a malformed deep link is rejected by the navigation library instead of by a
// parse crash inside a screen. Screens receive plain values, never NavBackStackEntry, which keeps
// them previewable and testable.
@Composable
private fun VaultGraph(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = VaultRoute.LIST,
        modifier = modifier,
    ) {
        composable(VaultRoute.LIST) {
            CredentialListScreen(
                onAddCredential = { navController.navigate(VaultRoute.ADD) },
                onOpenCredential = { id -> navController.navigate(VaultRoute.detail(id)) },
                onOpenBackup = { navController.navigate(VaultRoute.BACKUP) },
                onOpenGroups = { navController.navigate(VaultRoute.GROUPS) },
                onOpenSettings = { navController.navigate(VaultRoute.SETTINGS) },
                onOpenAutofill = { navController.navigate(VaultRoute.AUTOFILL) },
                onCheckPasswords = { navController.navigate(VaultRoute.CHECK_PASSWORDS) },
                onImportCsv = { navController.navigate(VaultRoute.IMPORT_CSV) },
            )
        }

        composable(VaultRoute.CHECK_PASSWORDS) {
            PasswordCheckScreen(
                onBack = { navController.popBackStack() },
                onOpenCredential = { id -> navController.navigate(VaultRoute.detail(id)) },
            )
        }

        composable(VaultRoute.SETTINGS) { backStackEntry ->
            val pinChanged by backStackEntry.savedStateHandle
                .getStateFlow(KEY_PIN_CHANGED, false)
                .collectAsStateWithLifecycle()
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onChangePin = { navController.navigate(VaultRoute.CHANGE_PIN) },
                onOpenLicences = { navController.navigate(VaultRoute.LICENCES) },
                pinChanged = pinChanged,
                onPinChangedShown = { backStackEntry.savedStateHandle[KEY_PIN_CHANGED] = false },
            )
        }
        composable(VaultRoute.CHANGE_PIN) {
            ChangePinScreen(
                onChanged = {
                    navController.previousBackStackEntry?.savedStateHandle?.set(KEY_PIN_CHANGED, true)
                    navController.popBackStack()
                },
                onCancel = { navController.popBackStack() },
            )
        }
        composable(VaultRoute.LICENCES) {
            LicencesScreen(onBack = { navController.popBackStack() })
        }

        composable(VaultRoute.GROUPS) {
            GroupListScreen(onBack = { navController.popBackStack() })
        }
        composable(VaultRoute.BACKUP) {
            VaultBackupScreen(
                onBack = { navController.popBackStack() },
                onImportCsv = { navController.navigate(VaultRoute.IMPORT_CSV) },
            )
        }
        composable(VaultRoute.IMPORT_CSV) {
            CsvImportScreen(onDone = { navController.popBackStack() })
        }
        composable(VaultRoute.AUTOFILL) {
            AutofillSettingsScreen(onBack = { navController.popBackStack() })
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

private const val VAULT_STATE_KEY = "vault"

/** Left on the settings entry by the screen that changed the PIN, so settings can say so. */
private const val KEY_PIN_CHANGED = "pin_changed"
