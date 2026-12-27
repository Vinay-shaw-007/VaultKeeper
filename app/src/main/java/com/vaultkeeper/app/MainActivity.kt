package com.vaultkeeper.app

import android.app.AlertDialog
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.vaultkeeper.app.presentation.navigation.VaultKeeperNavHost
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.RootDetectionManager
import com.vaultkeeper.app.security.RootStatus
import com.vaultkeeper.app.security.VaultSession
import com.vaultkeeper.app.security.protectVaultWindow
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

// LEARN: The single activity, deliberately thin -- it owns the window (edge-to-edge, theme, insets)
// and hands VaultKeeperNavHost the one fact it needs, whether the vault is open. Screen content and
// back-stack behaviour belong there.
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
    lateinit var session: VaultSession

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Before anything is drawn.
        protectVaultWindow()

        if (rootDetectionManager.check() == RootStatus.ROOTED) {
            showCompromisedDeviceDialog()
            return
        }

        enableEdgeToEdge()
        setContent {
            VaultKeeperTheme {
                // collectAsState, not the lifecycle-aware version, so that a lock while the app is
                // in the background is already known here when it comes back to draw.
                val unlocked by session.unlocked.collectAsState()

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
                        unlocked = unlocked,
                        isPinSet = pinManager::isPinSet,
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
