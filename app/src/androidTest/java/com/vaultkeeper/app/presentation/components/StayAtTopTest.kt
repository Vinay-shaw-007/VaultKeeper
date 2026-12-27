package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Which row is first on screen after the rows have changed. */
@RunWith(AndroidJUnit4::class)
class StayAtTopTest {

    @get:Rule
    val compose = createComposeRule()

    private val list = LazyListState()
    private var rows by mutableStateOf(('b'..'z').map { "row $it" })

    private fun show() = compose.setContent {
        val shown = rows
        StayAtTop(list, shown)
        LazyColumn(state = list, modifier = Modifier.height(200.dp)) {
            items(shown, key = { it }) { Text(it, Modifier.height(50.dp)) }
        }
    }

    @Test
    fun aRowAddedAboveTheFirstOneIsSeen() {
        show()

        rows = listOf("row a") + rows

        compose.onNodeWithText("row a").assertIsDisplayed()
    }

    @Test
    fun aNewOrderIsSeenFromItsStart() {
        show()

        rows = rows.reversed()

        compose.onNodeWithText("row z").assertIsDisplayed()
    }

    @Test
    fun somebodyHalfwayDownStaysWhereTheyAre() {
        show()
        compose.runOnIdle { list.requestScrollToItem(10) }
        compose.waitForIdle()

        rows = listOf("row a") + rows
        compose.waitForIdle()

        assertEquals(11, list.firstVisibleItemIndex)
    }
}
