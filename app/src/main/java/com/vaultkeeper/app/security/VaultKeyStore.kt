package com.vaultkeeper.app.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

// LEARN: The same seam KeyProvider draws for the Keystore, drawn here for persistence. The vault
// key handling does real cryptography worth testing -- PBKDF2 parameters, salt handling, two
// independent wrappings -- but SharedPreferences is an Android interface with no JVM
// implementation, so code that reached for a Context directly could only be tested on a device.
// Storing through this interface keeps that cryptography under `gradlew test` with an in-memory
// stand-in, while the production path stays a small class with nothing in it worth testing.
//
// Everything written here is ciphertext or a public salt. Nothing in this store is a secret on its
// own, which is why plain SharedPreferences is the right home for it.
interface VaultKeyStore {

    /** The vault passphrase wrapped by the PIN, or null when no vault exists yet. */
    fun readPinWrappedPassphrase(): String?

    /** PBKDF2 salt for the PIN-derived key. Not secret; it exists to defeat precomputed tables. */
    fun readPinSalt(): String?

    /**
     * Stores a wrapped passphrase and the salt that goes with it, replacing any earlier pair.
     *
     * One call for both, because neither opens anything without the other. Written one after the
     * other, being killed in between while the PIN was being changed would leave the old record
     * beside the new salt, and no PIN would ever open that vault again.
     *
     * @return false if they could not be stored, in which case the earlier pair is still in place.
     */
    fun writePinWrapping(record: String, salt: String): Boolean

    /** The same passphrase wrapped by the auth-bound key, or null if biometric unlock is unset. */
    fun readBiometricWrappedPassphrase(): String?

    fun writeBiometricWrappedPassphrase(record: String)

    fun clearBiometricWrappedPassphrase()

    /**
     * Consecutive failed unlock attempts.
     *
     * Persisted rather than kept in memory: an in-memory counter is cleared by force-stopping the
     * app, which would reduce the lockout to a five-guess-then-swipe-away loop and make a 4-digit
     * PIN exhaustible in a few minutes of tapping.
     */
    fun readFailedAttempts(): Int

    /** When the current wait ends, on the clock PinManager uses, or 0 when there is none. */
    fun readLockedUntil(): Long

    /** One call for both, so that being killed halfway cannot record a strike without its wait. */
    fun writeFailures(attempts: Int, lockedUntil: Long)

    /** Wipes every record, abandoning the vault. */
    fun clear()
}

/**
 * [VaultKeyStore] backed by private SharedPreferences.
 *
 * Plain preferences, not EncryptedSharedPreferences: what is written here is already ciphertext, so
 * a second encryption layer would be protecting ciphertext with ciphertext. Jetpack Security Crypto
 * was also deprecated in April 2025 in favour of exactly this -- using the Android Keystore
 * directly.
 */
class SharedPreferencesVaultKeyStore(
    private val context: Context,
) : VaultKeyStore {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun readPinWrappedPassphrase(): String? = preferences.getString(KEY_PIN_WRAPPED, null)

    override fun readPinSalt(): String? = preferences.getString(KEY_PIN_SALT, null)

    // commit(), not apply(): a vault the user was told was created, then lost to a process death
    // before the async write landed, is a vault they can never open again.
    //
    // A failed commit() -- the phone's storage is full -- has still changed what this process reads
    // back. Left like that, the new PIN would work until the app was next killed and the old one
    // afterwards, so the earlier pair is put back.
    override fun writePinWrapping(record: String, salt: String): Boolean {
        val oldRecord = readPinWrappedPassphrase()
        val oldSalt = readPinSalt()
        if (commitPinWrapping(record, salt)) return true
        commitPinWrapping(oldRecord, oldSalt)
        return false
    }

    /** Null removes. */
    // Lint would have this use edit(commit = true) { }, which does not say whether it worked.
    @SuppressLint("UseKtx")
    private fun commitPinWrapping(record: String?, salt: String?): Boolean =
        preferences.edit()
            .putString(KEY_PIN_WRAPPED, record)
            .putString(KEY_PIN_SALT, salt)
            .commit()

    override fun readBiometricWrappedPassphrase(): String? =
        preferences.getString(KEY_BIOMETRIC_WRAPPED, null)

    override fun writeBiometricWrappedPassphrase(record: String) {
        preferences.edit(commit = true) { putString(KEY_BIOMETRIC_WRAPPED, record) }
    }

    override fun clearBiometricWrappedPassphrase() {
        preferences.edit(commit = true) { remove(KEY_BIOMETRIC_WRAPPED) }
    }

    override fun readFailedAttempts(): Int = preferences.getInt(KEY_FAILED_ATTEMPTS, 0)

    override fun readLockedUntil(): Long = preferences.getLong(KEY_LOCKED_UNTIL, 0L)

    override fun writeFailures(attempts: Int, lockedUntil: Long) {
        preferences.edit(commit = true) {
            putInt(KEY_FAILED_ATTEMPTS, attempts)
            putLong(KEY_LOCKED_UNTIL, lockedUntil)
        }
    }

    override fun clear() {
        preferences.edit(commit = true) { clear() }
    }

    companion object {
        private const val PREFERENCES_NAME = "vault_keys"
        private const val KEY_PIN_WRAPPED = "passphrase_by_pin"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_BIOMETRIC_WRAPPED = "passphrase_by_biometric"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKED_UNTIL = "locked_until"
    }
}
