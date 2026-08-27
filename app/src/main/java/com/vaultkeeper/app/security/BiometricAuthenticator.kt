package com.vaultkeeper.app.security

// LEARN: The unlock path, wrapped behind an app-owned type so nothing else imports BiometricPrompt
// directly — that keeps ViewModels testable and makes adding androidx.biometric a one-file change
// (deferred this phase: its newest release is 1.4.0-alpha07 and Phase 1 pins stable versions only).
// The contract returns a result instead of throwing, because "no hardware", "not enrolled" and
// "user cancelled" are ordinary states that must fall back to the PIN rather than crash the unlock.
class BiometricAuthenticator {

    fun canAuthenticate(): Boolean =
        TODO("Phase 3: BiometricManager.canAuthenticate with BIOMETRIC_STRONG")

    suspend fun authenticate(): Result =
        TODO("Phase 3: BiometricPrompt bound to the Keystore key through a CryptoObject")

    sealed interface Result {
        data object Success : Result
        data object Cancelled : Result
        data class Unavailable(val reason: String) : Result
        data class Failed(val attemptsRemaining: Int) : Result
    }
}
