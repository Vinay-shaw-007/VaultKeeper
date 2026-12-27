package com.vaultkeeper.app.presentation.lock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The keypad as somebody holding the phone sideways, or not looking at it, meets it. */
@RunWith(AndroidJUnit4::class)
class PinScreenLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private var confirmEnabled by mutableStateOf(true)
    private var confirmed = 0

    private fun show(size: DpSize) = compose.setContent {
        DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
            VaultKeeperTheme {
                PinScreenLayout(
                    title = "VaultKeeper",
                    subtitle = "Enter your PIN to unlock",
                    enteredCount = 0,
                    status = PinStatus.wrongPin(attemptsLeft = 4),
                    keysEnabled = true,
                    confirmEnabled = confirmEnabled,
                    onDigit = {},
                    onBackspace = {},
                    onConfirm = { confirmed++ },
                )
            }
        }
    }

    private fun assertWholeKeypadIsDisplayed() {
        ('0'..'9').forEach { compose.onNodeWithText(it.toString()).assertIsDisplayed() }
        compose.onNodeWithContentDescription("Backspace").assertIsDisplayed()
        compose.onNodeWithContentDescription("Confirm").assertIsDisplayed()
        compose.onNodeWithText("Enter your PIN to unlock").assertIsDisplayed()
        compose.onNodeWithContentDescription("Incorrect PIN. 4 attempts left.").assertIsDisplayed()
    }

    @Test
    fun everyKeyFitsWhenThePhoneIsUpright() {
        show(DpSize(411.dp, 890.dp))
        assertWholeKeypadIsDisplayed()
    }

    @Test
    fun everyKeyFitsWhenThePhoneIsOnItsSide() {
        // The bottom row, with 0 and Confirm in it, used to be below the edge of the screen.
        show(DpSize(800.dp, 360.dp))
        assertWholeKeypadIsDisplayed()
    }

    @Test
    fun confirmIsAButtonThatSaysWhetherItCanBePressed() {
        show(DpSize(411.dp, 890.dp))
        val confirm = compose.onNodeWithContentDescription("Confirm")

        // Naming the key used to wipe all three of these, so a screen reader had only the name.
        confirm.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        confirm.assertHasClickAction().assertIsEnabled().performClick()
        assertEquals(1, confirmed)

        confirmEnabled = false
        confirm.assertIsNotEnabled()
    }
}
