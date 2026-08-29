package com.vaultkeeper.app.presentation.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

// LEARN: Not in the phase spec, but required by this project's own rule that screens receive plain
// values and never inject managers -- something has to be the Hilt-aware seam that reaches
// PinManager, and it has to survive configuration change so a rotation mid-setup does not lose the
// save in flight. What this ViewModel deliberately does *not* own is the two-entry flow itself:
// the first PIN stays in the screen's `remember` state, so no raw PIN is ever a field here.
@HiltViewModel
class SetPinViewModel @Inject constructor(
    private val pinManager: PinManager,
) : ViewModel() {

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _navigationEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One-shot "the PIN is stored, move on". SharedFlow for the reasons LockViewModel explains. */
    val navigationEvent: SharedFlow<Unit> = _navigationEvent.asSharedFlow()

    fun savePin(raw: String) {
        if (_saving.value) return
        viewModelScope.launch {
            _saving.value = true
            // setPin returns false only for a PIN below the minimum length, which the screen
            // already blocks. Checked anyway: navigating on to the lock screen without a stored
            // PIN would leave the user unable to get back in at all.
            if (pinManager.setPin(raw)) {
                _navigationEvent.emit(Unit)
            }
            _saving.value = false
        }
    }
}
