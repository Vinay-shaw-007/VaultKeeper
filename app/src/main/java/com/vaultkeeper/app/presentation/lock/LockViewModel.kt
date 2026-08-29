package com.vaultkeeper.app.presentation.lock

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.BiometricResult
import com.vaultkeeper.app.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Everything the lock screen can be doing. Exhaustive, so the UI cannot forget a case. */
sealed interface AuthState {
    data object Idle : AuthState
    data object Authenticated : AuthState
    data class Failed(val attempts: Int) : AuthState
    data class LockedOut(val remainingSeconds: Int) : AuthState
}

// LEARN: Why navigationEvent is a SharedFlow and authState is a StateFlow -- the two answer
// different questions. StateFlow models *current state*: it always has a value, replays that value
// to every new collector, and drops duplicates. That is exactly right for "the screen is locked out
// with 12 seconds left", which a recomposition or a rotation must be able to re-read.
//
// It is exactly wrong for "navigate to the list". A one-shot event replayed on collection fires
// again every time the screen re-subscribes -- rotate the device after unlocking and StateFlow
// would re-emit Authenticated and navigate a second time, pushing a duplicate destination onto the
// back stack. SharedFlow with the default replay = 0 has no value to redeliver: a collector that
// arrives after the emission simply never sees it, which is the correct behaviour for something
// already acted upon. extraBufferCapacity = 1 keeps emit() from suspending in the narrow window
// where the screen is between subscriptions.
@HiltViewModel
class LockViewModel @Inject constructor(
    private val pinManager: PinManager,
    private val biometricHelper: BiometricHelper,
) : ViewModel() {

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _navigationEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val navigationEvent: SharedFlow<Unit> = _navigationEvent.asSharedFlow()

    /** Lazy so that a JVM test which never shows the prompt never touches BiometricManager. */
    val biometricAvailability: BiometricResult by lazy { biometricHelper.availability() }

    private var lockoutJob: Job? = null

    init {
        // The counter is read from disk, so a lockout survives force-stopping the app. Without
        // this the throttle would be five guesses, swipe away, five more -- and 10,000 possible
        // PINs would fall in an afternoon.
        val attempts = pinManager.failedAttempts
        when {
            attempts >= MAX_ATTEMPTS -> startLockout()
            attempts > 0 -> _authState.value = AuthState.Failed(attempts)
        }
    }

    /**
     * Verifies [pin]. The raw value is a parameter and nothing else -- it is never assigned to a
     * field, so it cannot outlive this call or be read back out of the ViewModel.
     */
    fun submitPin(pin: String) {
        if (_authState.value is AuthState.LockedOut) return
        viewModelScope.launch {
            _message.value = null
            if (pinManager.verifyPin(pin)) {
                onAuthenticated()
                return@launch
            }
            val attempts = pinManager.failedAttempts
            if (attempts >= MAX_ATTEMPTS) {
                startLockout()
            } else {
                _authState.value = AuthState.Failed(attempts)
            }
        }
    }

    fun authenticateWithBiometric(activity: FragmentActivity) {
        if (_authState.value is AuthState.LockedOut) return
        viewModelScope.launch {
            // The cipher is the unlock. A Success without one, or one that fails to unwrap, is not
            // treated as authenticated -- the vault opens only if the Keystore actually operated.
            val cipher = pinManager.biometricUnlockCipher()
            when (val result = biometricHelper.authenticate(activity, cipher)) {
                is BiometricResult.Success -> {
                    val unlocked = result.cipher?.let(pinManager::completeBiometricUnlock) == true
                    if (unlocked) onAuthenticated() else _message.value = BIOMETRIC_FAILED_MESSAGE
                }
                BiometricResult.NotEnrolled -> _message.value = NO_BIOMETRIC_MESSAGE
                BiometricResult.NotAvailable -> _message.value = null
                // Blank means the user dismissed the prompt on purpose; there is nothing to say.
                is BiometricResult.Error -> _message.value = result.msg.ifBlank { null }
            }
        }
    }

    fun dismissMessage() {
        _message.value = null
    }

    private suspend fun onAuthenticated() {
        pinManager.resetFailedAttempts()
        _authState.value = AuthState.Authenticated
        _navigationEvent.emit(Unit)
    }

    private fun startLockout() {
        lockoutJob?.cancel()
        lockoutJob = viewModelScope.launch {
            for (remaining in LOCKOUT_SECONDS downTo 1) {
                _authState.value = AuthState.LockedOut(remaining)
                delay(ONE_SECOND_MILLIS)
            }
            // Only forgive the attempts once the wait has actually been served -- clearing them any
            // earlier would let the user restart the app to skip the remainder.
            pinManager.resetFailedAttempts()
            _authState.value = AuthState.Idle
        }
    }

    companion object {
        const val MAX_ATTEMPTS: Int = 5
        const val LOCKOUT_SECONDS: Int = 30
        const val NO_BIOMETRIC_MESSAGE: String = "No biometric enrolled — use your PIN."
        const val BIOMETRIC_FAILED_MESSAGE: String = "Biometric unlock unavailable — use your PIN."
        private const val ONE_SECOND_MILLIS = 1_000L
    }
}
