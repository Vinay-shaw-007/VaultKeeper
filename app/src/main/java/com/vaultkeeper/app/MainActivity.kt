package com.vaultkeeper.app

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
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.hilt.android.AndroidEntryPoint

// LEARN: The single activity, deliberately thin — it owns the window (edge-to-edge, theme, insets)
// and nothing else; screen content and back-stack behaviour belong to the NavHost. Keeping one
// activity means the lock state is process-wide rather than per-activity, so there is no second
// entry point that could surface vault content without passing through LockScreen.
// @AndroidEntryPoint is required for hiltViewModel() to resolve inside this activity's composables,
// even though the activity itself injects nothing today.
// innerPadding is passed down instead of consumed here so each screen scrolls under the system bars
// while keeping its content clear of them.
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
}
