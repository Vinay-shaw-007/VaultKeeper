package com.vaultkeeper.app.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.X509EncodedKeySpec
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
//
// LEARN: There are two keys here, and the split is the point.
//
// - The *master* key is a symmetric AES key with no authentication requirement. It exists to bind
//   data to this device. It is what stops a stolen file -- a cloud backup, a forensic image -- from
//   being attacked at all, because the attacker cannot use it anywhere but on this phone.
// - The *auth-bound* key requires a fresh Class 3 biometric for every private-key operation, and
//   that rule is enforced by the Keystore inside the TEE rather than by this app's code. Even code
//   running as root cannot make it decrypt without a real fingerprint.
//
// Neither alone is enough: the master key binds to the device but asks nothing of the user, and an
// auth-bound key alone would leave a user with no biometric hardware, or a changed enrolment, with
// no way in. The vault passphrase is therefore wrapped twice, once behind each -- see
// VaultPassphraseProvider.
interface KeyProvider {

    /** Returns the device-bound master key, creating it on first use. No user auth required. */
    fun getOrCreateKey(): SecretKey

    /** True once the master key exists, i.e. the vault has been initialised on this device. */
    fun hasKey(): Boolean

    /**
     * Destroys the master key. This permanently orphans the encrypted database: without the key
     * the wrapped SQLCipher passphrase can never be unwrapped again.
     */
    fun deleteKey()

    /**
     * The public half of the auth-bound key pair, usable **without** authentication.
     *
     * This asymmetry is what lets the app enrol biometric unlock silently: wrapping the passphrase
     * for the biometric path is a public-key encryption, so it needs no prompt. Only unwrapping it
     * later requires a fingerprint. A symmetric auth-bound key would have forced a biometric prompt
     * during PIN setup just to store the thing.
     */
    fun getOrCreateAuthBoundPublicKey(): PublicKey

    /**
     * The private half, whose every use the Keystore gates behind a Class 3 biometric.
     *
     * @throws KeyPermanentlyInvalidatedException if biometric enrolment changed since the key was
     * created. Callers must treat that as "biometric unlock is no longer available" and fall back
     * to the PIN -- never as vault loss.
     */
    fun getAuthBoundPrivateKey(): PrivateKey?

    fun hasAuthBoundKey(): Boolean

    /** Drops the auth-bound key, e.g. after it was invalidated by a biometric enrolment change. */
    fun deleteAuthBoundKey()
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
    private val authBoundAlias: String = DEFAULT_AUTH_BOUND_ALIAS,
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

    override fun hasAuthBoundKey(): Boolean = keyStore.containsAlias(authBoundAlias)

    override fun deleteAuthBoundKey() {
        val store = keyStore
        if (store.containsAlias(authBoundAlias)) store.deleteEntry(authBoundAlias)
    }

    override fun getOrCreateAuthBoundPublicKey(): PublicKey {
        if (!keyStore.containsAlias(authBoundAlias)) generateAuthBoundKeyPair()
        val fromKeystore = keyStore.getCertificate(authBoundAlias).publicKey

        // Re-created through KeyFactory on purpose. A PublicKey handed back by the Keystore still
        // carries its authorisation policy, and on several devices encrypting with it throws
        // because the key "requires user authentication". Rebuilding it from its encoded form
        // detaches it into an ordinary software key -- which is safe, since a public key is not a
        // secret and the private half never leaves the TEE.
        return KeyFactory.getInstance(fromKeystore.algorithm)
            .generatePublic(X509EncodedKeySpec(fromKeystore.encoded))
    }

    override fun getAuthBoundPrivateKey(): PrivateKey? =
        keyStore.getKey(authBoundAlias, null) as? PrivateKey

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

        // Deliberately NOT setUserAuthenticationRequired: this key has to be usable before the user
        // has authenticated, because it is the outer wrapping the PIN path unwraps first. The
        // auth-bound key pair below is the one that gates on a fingerprint.
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun generateAuthBoundKeyPair() {
        val builder = KeyGenParameterSpec.Builder(
            authBoundAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setKeySize(RSA_KEY_SIZE_BITS)
            .setUserAuthenticationRequired(true)
            // If the user adds or removes a fingerprint, this key is destroyed by the platform.
            // That is wanted: it means a newly enrolled finger cannot open a vault it was never
            // authorised for. The PIN wrapping is the safety net, so invalidation costs the user
            // their biometric shortcut, never their data.
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Timeout 0 = authenticate for every single use, and only a Class 3 biometric counts.
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            // The API 29 spelling of the same rule. -1 means "every use", and without
            // setUserAuthenticationValidityDurationSeconds a biometric is the only accepted factor.
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
            .apply { initialize(builder.build()) }
            .generateKeyPair()
    }

    companion object {
        const val DEFAULT_ALIAS: String = "vault_master_key"
        const val DEFAULT_AUTH_BOUND_ALIAS: String = "vault_auth_bound_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_SIZE_BITS = 256
        private const val RSA_KEY_SIZE_BITS = 2048
    }
}
