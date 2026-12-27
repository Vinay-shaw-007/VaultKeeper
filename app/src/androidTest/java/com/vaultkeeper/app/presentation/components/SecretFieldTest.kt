package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What other apps with accessibility access are told is in a password box. */
@RunWith(AndroidJUnit4::class)
class SecretFieldTest {

    @get:Rule
    val compose = createComposeRule()

    private val state = TextFieldState()

    private fun announced() =
        compose.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun aHiddenPasswordIsAnnouncedAsDotsAndAShownOneAsItself() {
        compose.setContent { SecretField(state = state, label = "Password", noun = "password") }

        compose.onNode(hasSetTextAction()).performTextInput("hunter2")
        assertEquals("hunter2", state.text.toString())
        assertEquals("•••••••", announced())

        compose.onNodeWithContentDescription("Show password").performClick()
        assertEquals("hunter2", announced())
    }
}
