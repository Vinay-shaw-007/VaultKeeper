package com.vaultkeeper.app

import android.app.AlertDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.vaultkeeper.app.presentation.navigation.VaultKeeperNavHost
import com.vaultkeeper.app.security.RootDetectionManager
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
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var rootDetectionManager: RootDetectionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (rootDetectionManager.check() == RootStatus.ROOTED) {
            showCompromisedDeviceDialog()
            return
        }

        enableEdgeToEdge()
        setContent {
            VaultKeeperTheme {
                val navController = rememberNavController()
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    VaultKeeperNavHost(
                        navController = navController,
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
