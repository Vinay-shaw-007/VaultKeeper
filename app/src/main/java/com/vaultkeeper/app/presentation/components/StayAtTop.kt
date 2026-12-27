package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

// LEARN: When its rows change, a LazyColumn keeps the row that was first on screen where it was. That
// is right for somebody halfway down and wrong at the top: a row put above the first one is then
// above the screen. Undoing a deletion looked as if nothing had come back, and sorting by "recently
// updated" hid the most recent entry.
//
// So a list that is at its top stays there. It has to be asked for while the new rows are being
// applied, before they are measured, which is why this is an effect with a key and not a coroutine.
/**
 * Keeps [list] at its top when [contents] changes, if that is where it is.
 *
 * Read the rows once, into a `val` beside this call, and give the list that `val`. A list that reads
 * them from state inside its own block can be measured with the new rows before this has run, and by
 * then it is no longer at its top.
 */
@Composable
fun StayAtTop(list: LazyListState, contents: Any?) {
    DisposableEffect(contents) {
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) {
            list.requestScrollToItem(0)
        }
        onDispose { }
    }
}
