package com.vaultkeeper.app.security

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

// LEARN: Why PBKDF2 with 100,000 iterations rather than a single SHA-256 -- SHA-256 is designed to
// be fast, which is exactly the wrong property for a password hash: a GPU computes billions of them
// per second, so a stolen hash falls to brute force at hardware speed. PBKDF2 is a *deliberately
// slow* key derivation function, and the iteration count is a cost multiplier applied equally to
// the one legitimate check and to every one of an attacker's guesses. The random per-PIN salt
// defeats the other half of the attack: without it a single precomputed table cracks every user of
// the app at once, and two users who chose the same PIN would be visibly identical on disk.
//
// Be honest about what that buys here, though. A 4-digit PIN has 10,000 possible values, so an
// attacker holding this record exhausts the entire space in around an hour even at 100,000
// iterations. PBKDF2 cannot fix that -- the keyspace is the problem, not the hash. Two other things
// do the real work: the record is encrypted with the non-exportable Keystore key, so it cannot be
// attacked off the device at all, and the persisted failed-attempt counter caps guessing on it.
// The slow hash is the third layer of that defence, not the first.
class PinManager(
    private val pinStore: PinStore,
    private val keystoreManager: KeystoreManager,
    private val dispatcher: CoroutineDispatcher,
) {

    /** True once a PIN exists. Cheap enough for the main thread -- it reads a single preference. */
    fun isPinSet(): Boolean = pinStore.readRecord() != null

    /** Consecutive failed verifications, surviving process death. */
    val failedAttempts: Int
        get() = pinStore.readFailedAttempts()

    /**
     * Hashes [raw] and stores it, replacing any existing PIN.
     *
     * @return false, having stored nothing, if [raw] is shorter than [MIN_PIN_LENGTH].
     */
    suspend fun setPin(raw: String): Boolean {
        if (raw.length < MIN_PIN_LENGTH) return false

        val salt = ByteArray(SALT_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = derive(raw, salt)

        // Salt and hash travel as one record so they cannot drift apart, and the whole thing is
        // wrapped with the Keystore key: what reaches the disk is unreadable off this device.
        pinStore.writeRecord(keystoreManager.encrypt(salt + hash).toBase64String())
        pinStore.writeFailedAttempts(0)
        return true
    }

    /**
     * Returns true if [raw] matches the stored PIN.
     *
     * Also maintains the failed-attempt counter -- reset on success, incremented on failure.
     * Keeping that here rather than in the caller means the count can never drift away from the
     * verifications that actually happened.
     */
    suspend fun verifyPin(raw: String): Boolean {
        val record = pinStore.readRecord() ?: return false
        val decoded = keystoreManager.decrypt(EncryptedPayload.fromBase64String(record))
        if (decoded.size <= SALT_SIZE_BYTES) return false

        val salt = decoded.copyOfRange(0, SALT_SIZE_BYTES)
        val expected = decoded.copyOfRange(SALT_SIZE_BYTES, decoded.size)

        // MessageDigest.isEqual, not contentEquals: it compares in constant time. A comparison that
        // returns early at the first differing byte leaks, through how long it took, how many
        // leading bytes were correct -- enough to reconstruct the hash one byte at a time.
        val matches = MessageDigest.isEqual(expected, derive(raw, salt))

        pinStore.writeFailedAttempts(if (matches) 0 else failedAttempts + 1)
        return matches
    }

    /** Clears the failed-attempt counter, e.g. once a lockout has been served in full. */
    fun resetFailedAttempts() {
        pinStore.writeFailedAttempts(0)
    }

    /**
     * Suspending because 100,000 iterations costs tens to hundreds of milliseconds -- the point of
     * the algorithm, but far too long to spend on the thread that is drawing the keypad.
     */
    private suspend fun derive(raw: String, salt: ByteArray): ByteArray = withContext(dispatcher) {
        // PBEKeySpec copies the characters and clearPassword() zeroes that copy, so the derived
        // secret does not outlive this call. The String itself cannot be wiped -- Java strings are
        // immutable and survive until the collector reaches them -- which is the honest limit of
        // "the raw PIN is never retained", and one more reason the stored record is encrypted.
        val characters = raw.toCharArray()
        val spec = PBEKeySpec(characters, salt, ITERATIONS, KEY_LENGTH_BITS)
        try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            characters.fill(' ')
        }
    }

    companion object {
        /** Four digits is the floor the UI enforces too; anything shorter is refused outright. */
        const val MIN_PIN_LENGTH: Int = 4

        // In Android's crypto providers since API 26, comfortably below this project's minSdk 29,
        // so there is no SHA-1 fallback path to keep alive.
        private const val ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val ITERATIONS = 100_000
        private const val KEY_LENGTH_BITS = 256
        private const val SALT_SIZE_BYTES = 16
    }
}
