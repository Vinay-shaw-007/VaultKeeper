package com.vaultkeeper.app.presentation.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.update.AppUpdate
import com.vaultkeeper.app.domain.update.UpdateLog
import com.vaultkeeper.app.domain.update.UpdateRules
import com.vaultkeeper.app.update.AppUpdates
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UpdateUiState(
    /** There is a newer version, and it is time to ask about it. */
    val ask: Boolean = false,
    /** One has been downloaded and waits to be installed. */
    val ready: Boolean = false,
    /** Installing it was tried and did not work. */
    val failed: Boolean = false,
)

// LEARN: Belongs to the list and to nothing else. That is where an unlock ends up, and it is the one
// screen where a question from Google or a restart cannot cost anybody a half-typed entry.
//
// It collects only while the list is on screen, which is also how the Play Store gets asked again
// after a time away: collecting starts over, and so does the look.
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val updates: AppUpdates,
    private val log: UpdateLog,
) : ViewModel() {

    private val postponed = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)

    val state: StateFlow<UpdateUiState> =
        combine(updates.state, postponed, failed) { update, postponed, failed ->
            UpdateUiState(
                ask = update == AppUpdate.AVAILABLE &&
                    UpdateRules.mayAsk(log.lastAskedAt, System.currentTimeMillis()),
                // Also after a failure, although there may be nothing to install any more. A card
                // that vanished when its button was pressed would leave the user guessing.
                ready = (update == AppUpdate.READY || failed) && !postponed,
                failed = failed,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), UpdateUiState())

    /**
     * Hands over to Google's question.
     *
     * Written down when it is shown and not when it is answered. The vault can lock behind the
     * question, which takes the answer with it, and the next unlock would then ask again. Checked
     * here once more, because [state] still says yes when the screen comes back to it.
     */
    fun onAsk(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val now = System.currentTimeMillis()
        if (UpdateRules.mayAsk(log.lastAskedAt, now) && updates.ask(launcher)) log.lastAskedAt = now
    }

    /** Not now. It comes back the next time the app is started. */
    fun onPostpone() {
        postponed.value = true
    }

    fun onInstall() {
        failed.value = false
        viewModelScope.launch { failed.value = !updates.install() }
    }
}
