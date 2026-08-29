package com.vaultkeeper.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.security.GeneralSecurityException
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
            ?: return createAndStorePassphrase()

        return try {
            unwrap(stored)
        } catch (_: GeneralSecurityException) {
            // LEARN: The orphaned-blob case, and why it must be recovered from rather than thrown.
            // A wrapped passphrase can outlive the key that wrapped it: a restored backup carries
            // the ciphertext to a device whose Keystore never held the key, and clearing app data
            // or an OS key rotation has the same effect. decrypt() then fails the GCM tag check,
            // which is the library working correctly -- it cannot tell "wrong key" from "tampered".
            //
            // Either way the vault file is unopenable and no amount of retrying changes that, so
            // the only non-crashing move is to declare it lost and start clean. Deleting the
            // database first is what keeps that decision honest: leaving the old file behind with
            // a fresh passphrase would produce a file SQLCipher rejects on every launch, turning a
            // one-time reset into a permanent crash loop.
            discardUnopenableVault()
            createAndStorePassphrase()
        } catch (_: IllegalArgumentException) {
            // EncryptedPayload.fromBase64String rejects a malformed blob before decryption is even
            // attempted -- corrupted or truncated storage rather than a key mismatch. The vault is
            // equally unopenable either way, so it takes the same recovery path.
            discardUnopenableVault()
            createAndStorePassphrase()
        }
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

    private fun discardUnopenableVault() {
        context.deleteDatabase(DATABASE_FILE_NAME)
        preferences.edit(commit = true) { remove(KEY_WRAPPED_PASSPHRASE) }
    }

    private fun unwrap(stored: String): ByteArray =
        keystoreManager.decrypt(EncryptedPayload.fromBase64String(stored))

    companion object {
        private const val PREFERENCES_NAME = "vault_keys"
        private const val KEY_WRAPPED_PASSPHRASE = "wrapped_db_passphrase"

        /**
         * Duplicated from VaultDatabase.FILE_NAME rather than imported: security must not depend
         * on the data layer, and this class is the one place that has to clean up after it.
         */
        private const val DATABASE_FILE_NAME = "vaultkeeper.db"

        /** 32 bytes = 256 bits, matching the master key strength. */
        private const val PASSPHRASE_SIZE_BYTES = 32
    }
}
