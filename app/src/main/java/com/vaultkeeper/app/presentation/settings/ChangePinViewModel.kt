package com.vaultkeeper.app.presentation.settings

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.presentation.lock.UnlockGate
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where changing the PIN has got to. */
sealed interface ChangePinStep {

    /** Nobody has proved who they are yet. */
    data object CurrentPin : ChangePinStep

    /** [failure] is why the last attempt was not saved, if there was one. */
    data class NewPin(val saving: Boolean = false, val failure: String? = null) : ChangePinStep

    data object Changed : ChangePinStep
}

// LEARN: Changing the PIN asks who is there first, although the vault is already open. Otherwise
// somebody handed an unlocked phone could set a PIN of their own in ten seconds, and the owner's
// would never work again. The step after the question can only be reached through the question:
// [saveNewPin] does nothing in any other state, and only [allowNewPin], which the gate runs when
// somebody has passed it, gets there.
//
// A fingerprint counts as an answer, which makes this screen the way back for somebody who has
// forgotten the PIN and still has their finger. It gives away nothing new, since the same finger
// already opens the vault. Without it, the next change to the phone's fingerprints would destroy
// the one key they had left.
//
// Being locked out of this screen by the auto-lock is harmless. Whoever comes back has just
// unlocked the vault, which is the same question.
@HiltViewModel
class ChangePinViewModel @Inject constructor(
    private val pinManager: PinManager,
    biometricHelper: BiometricHelper,
) : ViewModel() {

    /** The same limit on wrong PINs as the lock screen, counted together with it. */
    val gate = UnlockGate(pinManager, biometricHelper, viewModelScope)

    private val _step = MutableStateFlow<ChangePinStep>(ChangePinStep.CurrentPin)
    val step: StateFlow<ChangePinStep> = _step.asStateFlow()

    fun submitCurrentPin(pin: String) = gate.submitPin(pin) { allowNewPin() }

    fun useBiometric(activity: FragmentActivity) = gate.useBiometric(activity) { allowNewPin() }

    private fun allowNewPin() {
        if (_step.value == ChangePinStep.CurrentPin) _step.value = ChangePinStep.NewPin()
    }

    /** [pin] is a parameter and nothing else, as everywhere: it is never assigned to a field. */
    fun saveNewPin(pin: String) {
        val current = _step.value
        if (current !is ChangePinStep.NewPin || current.saving) return
        _step.value = ChangePinStep.NewPin(saving = true)

        viewModelScope.launch {
            _step.value = if (pinManager.changePin(pin)) {
                ChangePinStep.Changed
            } else {
                ChangePinStep.NewPin(failure = NOT_CHANGED_MESSAGE)
            }
        }
    }

    companion object {
        const val NOT_CHANGED_MESSAGE: String =
            "The new PIN could not be saved. Your old PIN still works. Try again."
    }
}
