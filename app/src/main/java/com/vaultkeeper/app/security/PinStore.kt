package com.vaultkeeper.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

// LEARN: The same seam KeyProvider draws for the Keystore, drawn here for persistence. PinManager
// does real cryptography that is worth testing -- PBKDF2 parameters, salt handling, constant-time
// comparison -- but SharedPreferences is an Android interface with no JVM implementation, so a
// PinManager that reached for a Context directly could only ever be tested on a device. Storing
// through this interface keeps the cryptography under `gradlew test` with an in-memory stand-in,
// while the production path stays a small class with nothing in it worth testing.
interface PinStore {

    /** The Keystore-encrypted salt-and-hash record, or null when no PIN has been set. */
    fun readRecord(): String?

    fun writeRecord(record: String)

    fun clearRecord()

    /**
     * Consecutive failed verifications.
     *
     * Persisted rather than kept in memory: an in-memory counter is cleared by force-stopping the
     * app, which would reduce the lockout to a five-guess-then-swipe-away loop and make a 4-digit
     * PIN exhaustible in a few minutes of tapping.
     */
    fun readFailedAttempts(): Int

    fun writeFailedAttempts(count: Int)
}

/**
 * [PinStore] backed by private SharedPreferences.
 *
 * Plain preferences, not EncryptedSharedPreferences: the record written here is already
 * AES-256-GCM ciphertext from [KeystoreManager], so a second encryption layer would be protecting
 * ciphertext with ciphertext. Jetpack Security Crypto was also deprecated in April 2025 in favour
 * of exactly this -- using the Android Keystore directly. Same reasoning as VaultPassphraseProvider.
 *
 * A separate preferences file from the vault passphrase, so that clearing a forgotten PIN can never
 * be implemented in a way that also orphans the database.
 */
class SharedPreferencesPinStore(
    private val context: Context,
) : PinStore {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun readRecord(): String? = preferences.getString(KEY_RECORD, null)

    // commit = true, not apply(): the same reasoning as VaultPassphraseProvider. A PIN the user was
    // told was saved, then lost to a process death before the async write landed, locks them out of
    // a vault whose data file is still sitting there.
    override fun writeRecord(record: String) {
        preferences.edit(commit = true) { putString(KEY_RECORD, record) }
    }

    override fun clearRecord() {
        preferences.edit(commit = true) { remove(KEY_RECORD) }
    }

    override fun readFailedAttempts(): Int = preferences.getInt(KEY_FAILED_ATTEMPTS, 0)

    override fun writeFailedAttempts(count: Int) {
        preferences.edit(commit = true) { putInt(KEY_FAILED_ATTEMPTS, count) }
    }

    companion object {
        private const val PREFERENCES_NAME = "vault_pin"
        private const val KEY_RECORD = "pin_record"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
    }
}
