package com.vaultkeeper.app.presentation.credential.list

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vaultkeeper.app.domain.model.CredentialSummary
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** That a row which comes back after a swipe stays, in a list like the real one. */
@RunWith(AndroidJUnit4::class)
class SwipeToDeleteTest {

    @get:Rule
    val compose = createComposeRule()

    private val all = listOf(entry(1, "GitHub"), entry(2, "Netflix"))
    private var rows by mutableStateOf(all)
    private val deleted = mutableListOf<Long>()

    private fun entry(id: Long, name: String) = CredentialSummary(
        id = id,
        siteName = name,
        siteUrl = null,
        username = "alice",
        createdAtEpochMillis = 0,
        updatedAtEpochMillis = 0,
    )

    private fun show() = compose.setContent {
        val shown = rows
        LazyColumn {
            items(shown, key = { it.id }) { credential ->
                SwipeableCredentialRow(
                    credential = credential,
                    now = 0,
                    showGroup = false,
                    revealed = false,
                    password = null,
                    onToggleReveal = {},
                    onOpen = {},
                    onDelete = {
                        deleted += credential.id
                        rows = rows - credential
                    },
                )
            }
        }
    }

    @Test
    fun anEntryThatIsBroughtBackIsNotDeletedAgain() {
        show()
        compose.onNodeWithText("GitHub").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(listOf(1L), deleted)

        rows = all
        compose.waitForIdle()

        assertEquals(listOf(1L), deleted)
        compose.onNodeWithText("GitHub").assertIsDisplayed()
    }

    @Test
    fun anEntryThatWasBroughtBackCanBeDeletedAfterAll() {
        show()
        repeat(2) {
            compose.onNodeWithText("GitHub").performTouchInput { swipeLeft() }
            compose.waitForIdle()
            rows = all
            compose.waitForIdle()
        }

        assertEquals(listOf(1L, 1L), deleted)
    }
}
