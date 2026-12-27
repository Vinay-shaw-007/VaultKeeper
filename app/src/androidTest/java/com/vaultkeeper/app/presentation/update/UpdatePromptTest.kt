package com.vaultkeeper.app.presentation.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vaultkeeper.app.domain.update.AppUpdate
import com.vaultkeeper.app.domain.update.UpdateLog
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import com.vaultkeeper.app.update.AppUpdates
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Instrumented: the question goes out by itself, and the card does what its buttons say. */
@RunWith(AndroidJUnit4::class)
class UpdatePromptTest {

    @get:Rule
    val compose = createComposeRule()

    private val updates = object : AppUpdates {
        override val state = MutableStateFlow(AppUpdate.NONE)
        var asked = 0
        var installs = 0

        override fun ask(launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean {
            asked++
            return true
        }

        override suspend fun install(): Boolean {
            installs++
            return false
        }
    }

    private fun show() {
        val log = object : UpdateLog {
            override var lastAskedAt: Long? = null
        }
        val viewModel = UpdateViewModel(updates, log)
        compose.setContent { VaultKeeperTheme { UpdatePrompt(viewModel = viewModel) } }
    }

    @Test
    fun asksOnceByItselfAndShowsNothingOfItsOwn() {
        show()
        compose.runOnIdle { assertEquals(0, updates.asked) }

        updates.state.value = AppUpdate.AVAILABLE
        compose.waitForIdle()

        assertEquals(1, updates.asked)
        compose.onNodeWithText("Restart").assertDoesNotExist()
    }

    @Test
    fun restartInstallsAndAFailureIsSaid() {
        updates.state.value = AppUpdate.READY
        show()

        compose.onNodeWithText("Restart").performClick()
        compose.waitForIdle()

        assertEquals(1, updates.installs)
        compose.onNodeWithText("The update couldn't be installed", substring = true).assertExists()
    }

    @Test
    fun laterTakesTheCardAway() {
        updates.state.value = AppUpdate.READY
        show()

        compose.onNodeWithText("Later").performClick()

        compose.onNodeWithText("Restart").assertDoesNotExist()
        assertEquals(0, updates.installs)
    }
}
