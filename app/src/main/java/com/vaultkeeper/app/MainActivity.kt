package com.vaultkeeper.app

import android.app.AlertDialog
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.compose.rememberNavController
import com.vaultkeeper.app.presentation.navigation.VaultKeeperNavHost
import com.vaultkeeper.app.presentation.navigation.VaultRoute
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.RootDetectionManager
import com.vaultkeeper.app.security.SecureClipboard
import com.vaultkeeper.app.security.RootStatus
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

// LEARN: The single activity, deliberately thin -- it owns the window (edge-to-edge, theme, insets)
// and nothing else; screen content and back-stack behaviour belong to the NavHost. Keeping one
// activity means the lock state is process-wide rather than per-activity, so there is no second
// entry point that could surface vault content without passing through LockScreen.
// The tamper check runs before setContent so a compromised device never composes vault UI at all --
// returning early is what makes the guard meaningful, since a dialog drawn over a live screen can
// be dismissed by an attacker who controls the device.
//
// FragmentActivity rather than ComponentActivity: every public androidx.biometric BiometricPrompt
// constructor takes a FragmentActivity (the library hosts its prompt in a fragment so it can
// survive configuration change; the Context-based constructor is @RestrictTo). FragmentActivity
// *is* a ComponentActivity, so enableEdgeToEdge, setContent, Hilt and hiltViewModel() are all
// unaffected -- and this is not AppCompatActivity, so the plain Material window theme still works.
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var rootDetectionManager: RootDetectionManager

    @Inject
    lateinit var pinManager: PinManager

    @Inject
    lateinit var secureClipboard: SecureClipboard

    /**
     * Finishes a clipboard wipe whose 30-second deadline expired while the app was in the
     * background. Android only permits clipboard access to the focused app, so this is the first
     * moment such a wipe can succeed -- and this being the only activity makes it app-wide.
     */
    override fun onResume() {
        super.onResume()
        secureClipboard.retryPendingWipe()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // LEARN: FLAG_SECURE, set before anything is drawn. It buys two things. The OS refuses to
        // screenshot or screen-record the app, and -- the one that actually leaks today -- vault
        // content stops being captured into the recents thumbnail, which is otherwise a picture of
        // decrypted passwords sitting in system storage for anyone who picks up an unlocked phone.
        // Every mainstream password manager sets it.
        //
        // Deliberately *not* gated on BuildConfig.DEBUG. Gating would mean the build under
        // development behaves differently from the one users run, so anything the flag breaks --
        // an OEM quirk, screen mirroring, Cast -- would surface only after release, which is the
        // opposite of what a security flag should do. The cost is real and one-directional: store
        // screenshots cannot be captured while this is set. The existing ones are in
        // playstore/screenshots/; retaking them means temporarily removing this call.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        if (rootDetectionManager.check() == RootStatus.ROOTED) {
            showCompromisedDeviceDialog()
            return
        }

        // Decided once, before the graph is built, and never revisited for the life of the
        // activity. Making it the NavHost's start destination -- rather than something LockScreen
        // could navigate to -- is what guarantees PIN creation is reachable only when no PIN
        // exists. isPinSet() reads a single preference, cheap enough for onCreate.
        //
        // The same single condition also chooses onboarding, which is why the first-run intro
        // needs no "already seen" flag of its own: a stored PIN is the record that onboarding
        // happened, so the two cannot disagree, and clearing app data correctly shows it again.
        // Onboarding leads into SET_PIN, so the first run is onboarding -> set_pin -> lock -> list.
        val startDestination =
            if (pinManager.isPinSet()) VaultRoute.LOCK else VaultRoute.ONBOARDING

        enableEdgeToEdge()
        setContent {
            VaultKeeperTheme {
                val navController = rememberNavController()
                // LEARN: contentWindowInsets = 0 here, and the reason is a bug this once caused.
                // A Scaffold insets its content for the status and navigation bars. Every
                // credential destination has its own Scaffold with a TopAppBar, which insets for
                // the status bar too -- so the bar was pushed down by that height twice, leaving
                // an empty band above the title that read as a second, blank app bar.
                // Insets belong to whichever composable actually draws to the screen edge, so this
                // outer Scaffold now contributes background only and each screen owns its own.
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                ) { innerPadding ->
                    VaultKeeperNavHost(
                        navController = navController,
                        startDestination = startDestination,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }
        }
    }

    /**
     * Terminal dialog shown on a device that failed the tamper check.
     *
     * setCancelable(false) also blocks the back button, so the only route out is the OK button.
     * finishAndRemoveTask() rather than finish(): it drops the task from the recents list too, so
     * the app cannot be resumed from a thumbnail without re-running this check.
     */
    private fun showCompromisedDeviceDialog() {
        AlertDialog.Builder(this)
            .setMessage(
                "This device appears to be compromised. VaultKeeper cannot run securely."
            )
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ -> finishAndRemoveTask() }
            .show()
    }
}
