package com.vaultkeeper.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.security.SecureRandom

// LEARN: SQLCipher needs raw passphrase bytes, but a Keystore key can never be exported to produce
// them -- getEncoded() returns null by design. The standard resolution is key wrapping: generate a
// random passphrase once, encrypt it with the Keystore key, and store only that ciphertext. The
// blob on disk is useless without the master key, which is non-exportable and bound to this device,
// so the passphrase inherits the hardware key's protection without ever being derived from it.
// The blob lives in plain SharedPreferences on purpose. EncryptedSharedPreferences would add a
// second, redundant encryption layer over data that is already ciphertext, and that library was
// deprecated in April 2025 anyway.
class VaultPassphraseProvider(
    private val context: Context,
    private val keystoreManager: KeystoreManager,
) {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    /**
     * Returns the SQLCipher passphrase, generating and wrapping it on first run.
     *
     * The returned array is deliberately **not** zeroed by callers. SupportOpenHelperFactory keeps
     * the reference in a private final field and re-reads it every time the database is reopened,
     * so wiping it would break the next connection rather than harden anything.
     */
    fun getOrCreatePassphrase(): ByteArray {
        val stored = preferences.getString(KEY_WRAPPED_PASSPHRASE, null)
        return if (stored == null) createAndStorePassphrase() else unwrap(stored)
    }

    /** True once a passphrase exists, i.e. the vault has been created on this device. */
    fun hasPassphrase(): Boolean = preferences.contains(KEY_WRAPPED_PASSPHRASE)

    private fun createAndStorePassphrase(): ByteArray {
        // SecureRandom, not Random: this is the single secret protecting the whole vault, and a
        // predictable PRNG would make the database openable without the device.
        val passphrase = ByteArray(PASSPHRASE_SIZE_BYTES)
        SecureRandom().nextBytes(passphrase)

        // commit = true, not the default apply(): if the process dies before an async write lands,
        // the next launch would generate a second passphrase and be unable to open the database
        // written with the first one. That is unrecoverable data loss, so blocking here -- once,
        // on first run only -- is the correct trade.
        preferences.edit(commit = true) {
            putString(KEY_WRAPPED_PASSPHRASE, keystoreManager.encrypt(passphrase).toBase64String())
        }

        return passphrase
    }

    private fun unwrap(stored: String): ByteArray =
        keystoreManager.decrypt(EncryptedPayload.fromBase64String(stored))

    companion object {
        private const val PREFERENCES_NAME = "vault_keys"
        private const val KEY_WRAPPED_PASSPHRASE = "wrapped_db_passphrase"

        /** 32 bytes = 256 bits, matching the master key strength. */
        private const val PASSPHRASE_SIZE_BYTES = 32
    }
}
