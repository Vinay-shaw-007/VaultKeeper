package com.vaultkeeper.app.security

import javax.crypto.Cipher

// LEARN: What changed here, and why. This class used to store a PBKDF2 *hash* of the PIN and
// compare against it -- so "unlocked" was a boolean the app decided, while the key that could
// decrypt the vault was usable regardless. An attacker who skipped the UI decrypted everything.
//
// Now there is no hash to compare. The PIN derives a key that unwraps the vault passphrase, so a
// correct PIN and a readable vault are the same event: unlocking *is* the decryption. A wrong PIN
// fails AES-GCM's authentication tag and there is nothing to bypass, because there was never a
// boolean to flip. Verification comes free from authenticated encryption.
//
// The failed-attempt counter stays here because it is policy rather than cryptography, and it is
// what caps guessing on the device once the Keystore layer has already made off-device guessing
// impossible.
class PinManager(
    private val passphraseProvider: VaultPassphraseProvider,
    private val store: VaultKeyStore,
    private val session: VaultSession,
) {

    /** True once a vault exists. Cheap enough for the main thread -- one preference read. */
    fun isPinSet(): Boolean = passphraseProvider.hasVault()

    /** Consecutive failed unlock attempts, surviving process death. */
    val failedAttempts: Int
        get() = store.readFailedAttempts()

    /**
     * Creates the vault behind [raw] and opens the session.
     *
     * @return false, having created nothing, if [raw] is shorter than [MIN_PIN_LENGTH].
     */
    suspend fun setPin(raw: String): Boolean {
        if (raw.length < MIN_PIN_LENGTH) return false

        session.unlock(passphraseProvider.createVault(raw))
        return true
    }

    /**
     * Attempts to unlock with [raw]; on success the vault passphrase is held for this process.
     *
     * The raw PIN is a parameter and nothing else -- it is never assigned to a field, so it cannot
     * outlive this call.
     */
    suspend fun verifyPin(raw: String): Boolean {
        val passphrase = passphraseProvider.unlockWithPin(raw)

        if (passphrase == null) {
            store.writeFailedAttempts(failedAttempts + 1)
            return false
        }
        session.unlock(passphrase)
        store.writeFailedAttempts(0)

        // Repairs the biometric path whenever it is missing -- a fingerprint enrolled after setup,
        // a key invalidated by an enrolment change, or a record an older build wrote that can no
        // longer be unwrapped. Wrapping needs no prompt, so this is silent.
        passphraseProvider.ensureBiometricEnrolled(passphrase)
        return true
    }

    /** A locked Cipher for BiometricPrompt, or null when biometric unlock is unavailable. */
    fun biometricUnlockCipher(): Cipher? = passphraseProvider.biometricUnlockCipher()

    /**
     * Completes a biometric unlock using the cipher the prompt authenticated.
     *
     * The cipher only works because the Keystore saw a Class 3 match, so this cannot succeed on a
     * "the callback said yes" basis alone -- the hardware had to cooperate.
     */
    fun completeBiometricUnlock(authenticatedCipher: Cipher): Boolean {
        val passphrase = passphraseProvider.unlockWithBiometric(authenticatedCipher)

        if (passphrase == null) {
            // The fingerprint matched but the record would not unwrap, so that record is unusable
            // and will stay unusable. Discarding it stops the UI offering a path that cannot work
            // and lets the next PIN unlock write a fresh one.
            passphraseProvider.discardBiometricUnlock()
            return false
        }
        session.unlock(passphrase)
        store.writeFailedAttempts(0)
        return true
    }

    /** Clears the failed-attempt counter, e.g. once a lockout has been served in full. */
    fun resetFailedAttempts() {
        store.writeFailedAttempts(0)
    }

    companion object {
        /** Four digits is the floor the UI enforces too; anything shorter is refused outright. */
        const val MIN_PIN_LENGTH: Int = 4
    }
}
