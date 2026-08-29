package com.vaultkeeper.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

// LEARN: Why the Android Keystore instead of a key in a file or SharedPreferences -- a stored key is
// only as safe as the storage, and anything this process can read, a process that has rooted the
// device or restored an app backup can read too. A Keystore key is never handed to the app at all:
// getEncoded() returns null, and encrypt/decrypt are executed by a separate system process that the
// app sends plaintext to and receives ciphertext from. "Hardware-backed" goes one step further and
// keeps the key inside the TEE or a StrongBox secure element, so it cannot leave the chip even if
// the whole Android OS is compromised. The key is also non-exportable off the device: an attacker
// with a copy of the database file and no access to this specific phone has nothing to attack.
interface KeyProvider {

    /** Returns the vault master key, creating it on first use. */
    fun getOrCreateKey(): SecretKey

    /** True once the master key exists, i.e. the vault has been initialised on this device. */
    fun hasKey(): Boolean

    /**
     * Destroys the master key. This permanently orphans the encrypted database: without the key
     * the wrapped SQLCipher passphrase can never be unwrapped again.
     */
    fun deleteKey()
}

/**
 * [KeyProvider] backed by the real Android Keystore.
 *
 * Unit tests substitute an in-memory implementation instead -- see KeystoreManagerTest. That seam
 * exists because the AndroidKeyStore provider does not exist on a JVM, so the cryptography could
 * otherwise only be tested on a device.
 */
class AndroidKeystoreKeyProvider(
    private val alias: String = DEFAULT_ALIAS,
) : KeyProvider {

    private val keyStore: KeyStore
        get() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun getOrCreateKey(): SecretKey {
        val existing = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
        return existing?.secretKey ?: generateKey()
    }

    override fun hasKey(): Boolean = keyStore.containsAlias(alias)

    override fun deleteKey() {
        val store = keyStore
        if (store.containsAlias(alias)) store.deleteEntry(alias)
    }

    private fun generateKey(): SecretKey {
        // StrongBox is a dedicated security chip. It is present on Pixel 3+ and recent Samsung
        // flagships but absent on most devices and on every emulator, and asking for it where it
        // does not exist throws rather than degrading -- hence the explicit fallback.
        return try {
            generateKey(useStrongBox = true)
        } catch (_: StrongBoxUnavailableException) {
            generateKey(useStrongBox = false)
        }
    }

    private fun generateKey(useStrongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            // Randomized encryption forces a fresh IV per operation and forbids the caller from
            // supplying one. Reusing an IV under GCM is catastrophic -- it leaks the XOR of the
            // plaintexts and can expose the authentication subkey -- so the platform simply
            // refuses to let the app make that mistake.
            .setRandomizedEncryptionRequired(true)
            .setIsStrongBoxBacked(useStrongBox)
            .build()

        // TODO(Phase 4): add setUserAuthenticationRequired(true) plus
        //  setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG) so the key can only be used
        //  after an unlock, and pass the resulting Cipher to BiometricPrompt as a CryptoObject.
        //  Deliberately deferred past Phase 3: the app lock authenticates the *user* but does not
        //  yet gate any decryption, and setting this now would make the key unusable outside an
        //  unlock window -- breaking VaultPassphraseProvider the moment a screen opens the vault.
        //  Binding the prompt to the key belongs in the same change that first reads credentials.
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    companion object {
        const val DEFAULT_ALIAS: String = "vault_master_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_SIZE_BITS = 256
    }
}
