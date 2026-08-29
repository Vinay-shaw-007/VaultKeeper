package com.vaultkeeper.app.security

import androidx.fragment.app.FragmentActivity
import javax.crypto.Cipher

/**
 * A [BiometricHelper] whose answers are scripted rather than sensed.
 *
 * LEARN: This is the whole reason BiometricHelper is an interface. BiometricManager and
 * BiometricPrompt only exist on a device and only resolve when a human touches a sensor, so a
 * ViewModel depending on the concrete class could only be tested by hand, on hardware, once per
 * outcome. Scripting the result here lets "the user cancelled the prompt" and "the fingerprint
 * matched but the key would not unwrap" be ordinary test cases.
 *
 * [authenticateResult] is a lambda so a test can vary the answer across calls -- first refuse, then
 * accept -- without a second fake.
 */
class FakeBiometricHelper(
    private val availability: BiometricResult = BiometricResult.NotEnrolled,
    private val authenticateResult: (Cipher?) -> BiometricResult = { BiometricResult.NotAvailable },
) : BiometricHelper {

    var authenticateCalls: Int = 0
        private set

    override fun availability(): BiometricResult = availability

    override suspend fun authenticate(
        activity: FragmentActivity,
        cipher: Cipher?,
    ): BiometricResult {
        authenticateCalls++
        return authenticateResult(cipher)
    }
}
