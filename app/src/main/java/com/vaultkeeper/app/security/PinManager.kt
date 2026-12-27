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

        openSession(passphraseProvider.createVault(raw))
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
        store.writeFailedAttempts(0)

        // Repairs the biometric path whenever it is missing -- a fingerprint enrolled after setup,
        // a key invalidated by an enrolment change, or a record an older build wrote that can no
        // longer be unwrapped. Wrapping needs no prompt, so this is silent.
        passphraseProvider.ensureBiometricEnrolled(passphrase)
        openSession(passphrase)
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
        store.writeFailedAttempts(0)
        openSession(passphrase)
        return true
    }

    // Always the last step of an unlock. The lock screen is taken off the display the moment the
    // session opens, and its ViewModel is cancelled with it, so anything after this might not run.
    // The session keeps its own copy, which leaves this one free to be wiped.
    private fun openSession(passphrase: ByteArray) {
        session.unlock(passphrase)
        passphrase.fill(0)
    }

    /** Clears the failed-attempt counter, e.g. once a lockout has been served in full. */
    fun resetFailedAttempts() {
        store.writeFailedAttempts(0)
    }

    companion object {
        /**
         * The shortest PIN a *new* vault may be created with. [setPin] refuses anything shorter
         * and the creation screen keeps its confirm button disabled until it is reached.
         *
         * Six rather than four because this is the one number in the app an attacker's cost scales
         * directly off. The Keystore layer already makes an offline attack impossible, so guessing
         * has to happen on the device against the persisted five-strike lockout -- and against
         * that lockout a four-digit keyspace is exhaustible in roughly 17 hours, which is a long
         * lunch rather than a real barrier. Six digits makes the same walk take about seven years.
         * Nothing else had to change to buy that: the cost falls entirely on the attacker, since a
         * user types two extra digits once per unlock and usually not even that, because the
         * fingerprint path is the one they actually use.
         */
        const val MIN_PIN_LENGTH: Int = 6

        /**
         * The shortest PIN the *unlock* paths will submit, which is deliberately not the same
         * number.
         *
         * A minimum is a policy about PINs being created, and the vault does not store the length
         * of the PIN that already exists -- only a blob that a correct PIN unwraps. So raising
         * [MIN_PIN_LENGTH] cannot re-key a vault created under an older, lower minimum; it can
         * only refuse to submit the PIN that vault actually has. Gating the keypad on the new
         * policy would therefore lock the owner out of their own data permanently, with no error
         * that explains why and no recovery short of wiping the vault -- the precise failure this
         * codebase refuses everywhere else (the undo window, import's merge, ON DELETE SET NULL,
         * the absent fallbackToDestructiveMigration).
         *
         * So the unlock paths keep the original floor. It costs nothing: a wrong PIN of any length
         * fails GCM's authentication tag exactly as it always did and still burns a strike, so
         * this widens what may be *typed*, never what may be *accepted*.
         *
         * It governs the confirm button and nothing else. The dots on the lock screen show
         * [MIN_PIN_LENGTH], because they are the only thing telling the user how long a PIN should
         * be, and showing the floor there made a freshly created six-digit PIN look like the change
         * had not taken.
         */
        const val MIN_UNLOCK_PIN_LENGTH: Int = 4
    }
}
