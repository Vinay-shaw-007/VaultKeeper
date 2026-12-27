package com.vaultkeeper.app.presentation.lock

import androidx.fragment.app.FragmentActivity
import com.vaultkeeper.app.presentation.components.PinStatus
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.BiometricResult
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.PinResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Everything a PIN prompt can be doing. Exhaustive, so the UI cannot forget a case. */
sealed interface GateState {
    data object Idle : GateState

    /** A PIN or a fingerprint is being checked, which takes about half a second. */
    data object Checking : GateState
    data class WrongPin(val attemptsLeft: Int) : GateState
    data class LockedOut(val remainingSeconds: Int) : GateState

    /** A lockout has just been served. Said, or the keys coming back on would go unnoticed. */
    data object WaitOver : GateState
}

/** What a prompt shows: its [state], and [error], something that went wrong besides a wrong PIN. */
data class GateUiState(val state: GateState = GateState.Idle, val error: String? = null) {

    /** Digits can be typed. */
    val keysEnabled: Boolean get() = !checking && state !is GateState.LockedOut

    val checking: Boolean get() = state is GateState.Checking

    val status: PinStatus?
        get() = when (state) {
            GateState.Checking -> PinStatus.checking()
            is GateState.LockedOut -> PinStatus.lockedOut(state.remainingSeconds)
            else -> error?.let { PinStatus(it, isError = true) } ?: when (state) {
                is GateState.WrongPin -> PinStatus.wrongPin(state.attemptsLeft)
                GateState.WaitOver -> PinStatus("You can enter your PIN now.")
                else -> null
            }
        }
}

// LEARN: Asking for a PIN or a fingerprint, for any ViewModel that needs to: the lock screen, and
// the prompt before an export. They were two copies that had already drifted apart. One knew about
// the lockout and the other did not, which is how the export prompt came to accept any number of
// wrong PINs.
//
// How many wrong PINs are allowed and how long the wait is are PinManager's business. This class
// turns its answers into something to draw, and nothing it does could get around them.
//
// There is no "unlocked" state. Opening the vault opens VaultSession, and that is the one record of
// it. A gate can outlive the unlock it performed, and would still be saying "unlocked" the next time
// the vault locked.
class UnlockGate(
    private val pinManager: PinManager,
    private val biometricHelper: BiometricHelper,
    private val scope: CoroutineScope,
) {
    private val _ui = MutableStateFlow(GateUiState())
    val ui: StateFlow<GateUiState> = _ui.asStateFlow()

    /** Lazy so that a JVM test which never shows the prompt never touches BiometricManager. */
    private val sensorReady: Boolean by lazy { biometricHelper.availability() is BiometricResult.Success }

    /**
     * Whether offering a fingerprint could lead anywhere.
     *
     * A sensor with a finger enrolled is half of it. The vault also needs its own copy of the key
     * for that sensor, which it does not have if the finger was added after the vault was made, or
     * if Android destroyed it because the fingerprints changed. The next PIN unlock writes one.
     */
    val biometricReady: Boolean get() = sensorReady && pinManager.hasBiometricUnlock

    private var countdown: Job? = null

    init {
        // Both of these are read from disk, so force-stopping the app neither skips a wait nor
        // hides that somebody has been guessing.
        when {
            pinManager.lockoutRemainingMillis() > 0 -> showLockout()
            pinManager.attemptsLeft < PinManager.ATTEMPTS_PER_ROUND ->
                show(GateState.WrongPin(pinManager.attemptsLeft))
        }
    }

    /**
     * Verifies [pin], and runs [onUnlocked] if it was right.
     *
     * The raw value is a parameter and nothing else -- it is never assigned to a field, so it
     * cannot outlive this call or be read back out.
     */
    fun submitPin(pin: String, onUnlocked: suspend () -> Unit = {}) {
        if (!_ui.value.keysEnabled) return
        show(GateState.Checking)
        scope.launch {
            when (val result = pinManager.verifyPin(pin)) {
                PinResult.Unlocked -> {
                    show(GateState.Idle)
                    onUnlocked()
                }
                is PinResult.Wrong -> show(GateState.WrongPin(result.attemptsLeft))
                PinResult.LockedOut -> showLockout()
            }
        }
    }

    /**
     * Shows the system's fingerprint prompt, and runs [onUnlocked] if it opened the vault.
     *
     * Allowed during a lockout too -- see PinManager for why the wait is only for PINs.
     */
    fun useBiometric(activity: FragmentActivity, onUnlocked: suspend () -> Unit = {}) {
        if (_ui.value.checking) return
        scope.launch {
            val cipher = pinManager.biometricUnlockCipher()
            if (cipher == null) {
                // Asking anyway would accept the finger and then fail.
                showError(ENTER_PIN_ONCE_MESSAGE)
                return@launch
            }
            when (val result = biometricHelper.authenticate(activity, cipher)) {
                is BiometricResult.Success -> {
                    countdown?.cancel()
                    show(GateState.Checking)
                    // The cipher is the unlock. A Success without one, or one that fails to unwrap,
                    // is not an authentication: the vault opens only if the Keystore operated.
                    if (result.cipher != null && pinManager.completeBiometricUnlock(result.cipher)) {
                        show(GateState.Idle)
                        onUnlocked()
                    } else {
                        show(GateState.Idle, BIOMETRIC_FAILED_MESSAGE)
                        if (pinManager.lockoutRemainingMillis() > 0) showLockout()
                    }
                }
                BiometricResult.NotEnrolled -> showError(NO_BIOMETRIC_MESSAGE)
                BiometricResult.NotAvailable -> showError(null)
                // Blank means the user dismissed the prompt on purpose; they are looking at the
                // keypad now and have nothing to learn from an error about it.
                is BiometricResult.Error -> showError(result.msg.ifBlank { null })
            }
        }
    }

    fun dismissError() = showError(null)

    private fun showLockout() {
        countdown?.cancel()
        countdown = scope.launch {
            pinManager.lockoutCountdown().collect { seconds ->
                show(if (seconds > 0) GateState.LockedOut(seconds) else GateState.WaitOver)
            }
        }
    }

    private fun show(state: GateState, error: String? = null) {
        _ui.value = GateUiState(state, error)
    }

    private fun showError(error: String?) {
        _ui.value = _ui.value.copy(error = error)
    }

    companion object {
        const val NO_BIOMETRIC_MESSAGE: String = "No biometric enrolled — use your PIN."
        const val ENTER_PIN_ONCE_MESSAGE: String =
            "Your fingerprints have changed. Enter your PIN once to use them here again."
        const val BIOMETRIC_FAILED_MESSAGE: String = "Biometric unlock unavailable — use your PIN."
    }
}
