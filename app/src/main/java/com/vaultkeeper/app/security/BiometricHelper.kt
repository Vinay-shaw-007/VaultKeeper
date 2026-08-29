package com.vaultkeeper.app.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// LEARN: Why BIOMETRIC_STRONG (Class 3) and never BIOMETRIC_WEAK (Class 2). Android grades every
// biometric sensor by how hard it is to fool: Class 3 requires a spoof-and-imposter acceptance rate
// under 7%, a hardware-backed matcher running inside the TEE, and cryptographically signed results.
// Class 2 has looser accuracy limits and its matching may happen in ordinary software -- typically
// camera-based face unlock on mid-range phones, which a printed photo or a relative's face can
// sometimes pass. The distinction is not advisory: the platform will only let a Class 3
// authentication unlock a Keystore key, because only Class 3 results are trustworthy enough to gate
// cryptography. Requesting STRONG here is therefore also what keeps the door open for Phase 4 to
// bind the vault key to the prompt through a CryptoObject.
//
// Concretely on the test device: the ultrasonic fingerprint sensor is Class 3 and will be offered;
// its face unlock is Class 2 and will not be, which is the intended behaviour rather than a bug.
sealed interface BiometricResult {
    /**
     * Authentication succeeded.
     *
     * [cipher] is the CryptoObject cipher the Keystore unlocked, non-null whenever one was
     * supplied. It is the actual proof: a caller cannot fake it by faking this callback, because
     * only a Class 3 match authorises the key it is bound to.
     */
    data class Success(val cipher: javax.crypto.Cipher? = null) : BiometricResult

    /**
     * Something went wrong, or the user dismissed the prompt.
     *
     * [msg] is blank for a deliberate dismissal -- tapping "Use PIN" or the back gesture. Callers
     * should stay silent on a blank message: the user has already told us what they want to do
     * next, and "Authentication canceled" is noise on top of the PIN pad they are now looking at.
     */
    data class Error(val msg: String) : BiometricResult

    /** No usable Class 3 hardware on this device, or it is temporarily unavailable. */
    data object NotAvailable : BiometricResult

    /** Class 3 hardware exists but the user has not enrolled a fingerprint or face. */
    data object NotEnrolled : BiometricResult
}

/**
 * The biometric unlock path, behind an app-owned interface.
 *
 * The interface exists for the same reason [KeyProvider]'s does: BiometricManager and
 * BiometricPrompt only work on a device, so a LockViewModel that depended on the concrete class
 * could not be unit tested at all. Splitting it lets the failed-attempt lockout -- the part with
 * real logic in it -- run under `gradlew test`.
 */
interface BiometricHelper {

    /**
     * Whether a Class 3 biometric can be used right now, expressed as the same result type so the
     * caller can render one message for "not enrolled" whether it was discovered up front or only
     * once the prompt was shown.
     */
    fun availability(): BiometricResult

    /**
     * Shows the system prompt and suspends until it resolves.
     *
     * Takes the activity per call rather than holding one: this is a `@Singleton`, and a retained
     * Activity reference in a singleton is a leak of an entire view hierarchy.
     */
    suspend fun authenticate(activity: FragmentActivity, cipher: Cipher?): BiometricResult
}

class AndroidBiometricHelper(
    private val context: Context,
) : BiometricHelper {

    override fun availability(): BiometricResult =
        when (BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricResult.Success()
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricResult.NotEnrolled
            else -> BiometricResult.NotAvailable
        }

    override suspend fun authenticate(activity: FragmentActivity, cipher: Cipher?): BiometricResult =
        suspendCancellableCoroutine { continuation ->
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {

                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult,
                    ) {
                        if (continuation.isActive) {
                            continuation.resume(BiometricResult.Success(result.cryptoObject?.cipher))
                        }
                    }

                    override fun onAuthenticationError(
                        errorCode: Int,
                        errString: CharSequence,
                    ) {
                        if (!continuation.isActive) return
                        continuation.resume(
                            when (errorCode) {
                                BiometricPrompt.ERROR_NO_BIOMETRICS -> BiometricResult.NotEnrolled

                                BiometricPrompt.ERROR_HW_NOT_PRESENT,
                                BiometricPrompt.ERROR_HW_UNAVAILABLE,
                                -> BiometricResult.NotAvailable

                                // Deliberate dismissal: report it, say nothing about it.
                                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                                BiometricPrompt.ERROR_USER_CANCELED,
                                BiometricPrompt.ERROR_CANCELED,
                                -> BiometricResult.Error("")

                                else -> BiometricResult.Error(errString.toString())
                            },
                        )
                    }

                    // onAuthenticationFailed is deliberately not overridden. It fires for a single
                    // unrecognised finger, which is not terminal -- the prompt stays up and the
                    // user tries again. Resuming here would tear down a prompt that is still live.
                },
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock VaultKeeper")
                .setSubtitle("Confirm it is you to open the vault")
                // Required whenever DEVICE_CREDENTIAL is not among the allowed authenticators --
                // without it the builder throws. It is also the PIN fallback's entry point.
                .setNegativeButtonText("Use PIN")
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                // Passive modalities (face, iris) can match from across a room without the user
                // meaning to unlock anything. Requiring an explicit confirmation tap is the right
                // trade for a password vault, at the cost of one extra tap on fingerprint.
                .setConfirmationRequired(true)
                .build()

            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
            // With a cipher the Keystore itself gates the unlock; without one the prompt is only
            // an identity check. The vault always passes a cipher.
            if (cipher == null) {
                prompt.authenticate(promptInfo)
            } else {
                prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
            }
        }
}
