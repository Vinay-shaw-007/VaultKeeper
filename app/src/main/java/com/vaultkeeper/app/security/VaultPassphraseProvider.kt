package com.vaultkeeper.app.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Erases the vault database file.
 *
 * A one-method interface rather than a Context, so VaultPassphraseProvider stays JVM-testable --
 * the same reason KeyProvider and VaultKeyStore are interfaces.
 */
fun interface VaultFileEraser {
    fun eraseVaultDatabase()
}

// LEARN: Envelope encryption -- one data key, wrapped independently by two key-encryption-keys.
//
// The data key is the 32-byte SQLCipher passphrase. It is never stored in the clear; it is stored
// twice, wrapped two different ways, and either one can recover it:
//
//   passphrase_by_pin = masterKey.encrypt( pinKey.encrypt(passphrase) )
//   passphrase_by_bio = authBoundPublicKey.encrypt(passphrase)
//
// Why the PIN path is wrapped *twice*. PBKDF2 over a 4-digit PIN is only 10,000 possibilities, so a
// blob protected by the PIN alone would fall to an offline attack in well under a second on a GPU.
// Wrapping that result again with the device-bound Keystore key means an attacker holding a copy of
// the file -- a cloud backup, a forensic image -- cannot begin guessing at all, because the outer
// layer only opens on this phone. The PIN then adds a second factor on top of device binding
// instead of replacing it, and guessing is forced through the app where the lockout applies.
//
// Why the biometric path is separate rather than derived from the PIN. The auth-bound key's rule is
// enforced by the Keystore in the TEE, so even code running as root cannot decrypt without a real
// Class 3 fingerprint. It is the stronger of the two paths. It is also the more fragile one: adding
// or removing a fingerprint permanently invalidates that key. Because the PIN wrapping is an
// independent copy of the same passphrase, that invalidation costs the user their shortcut and
// never their data -- which is exactly why real password managers always keep a knowledge factor.
class VaultPassphraseProvider(
    private val store: VaultKeyStore,
    private val fileEraser: VaultFileEraser,
    private val keystoreManager: KeystoreManager,
    private val keyProvider: KeyProvider,
    private val dispatcher: CoroutineDispatcher,
) {

    /** True once a vault exists on this device. Cheap: one preference read. */
    fun hasVault(): Boolean = store.readPinWrappedPassphrase() != null

    /** True when a biometric wrapping has been stored and can be attempted. */
    fun hasBiometricUnlock(): Boolean = store.readBiometricWrappedPassphrase() != null

    /**
     * Creates the vault: a fresh random passphrase, wrapped by [pin] and, where the hardware
     * allows, by the auth-bound key as well.
     *
     * @return the passphrase, so the caller can open the session immediately, or null if it could
     *   not be stored. A vault whose key is written nowhere would be empty for good at next launch.
     */
    suspend fun createVault(pin: String): ByteArray? = withContext(dispatcher) {
        // A new vault means a new passphrase, so any database still on disk was encrypted with a
        // passphrase nobody holds any more. Leaving it would make SQLCipher reject the file on
        // every launch -- a permanent crash loop instead of a one-time reset.
        fileEraser.eraseVaultDatabase()

        // SecureRandom, not Random: this is the single secret protecting the whole vault, and a
        // predictable PRNG would make the database openable without the device.
        val passphrase = ByteArray(PASSPHRASE_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
        val salt = newSalt()
        val stored = store.writePinWrapping(wrapWithPin(passphrase, pin, salt), salt.toBase64())
        if (!stored) return@withContext null

        enrolBiometric(passphrase)
        passphrase
    }

    // LEARN: Changing the PIN changes one of the two wrappings and nothing else. The passphrase
    // underneath stays the same, so not a byte of the database is rewritten, and the fingerprint
    // copy, which never knew the PIN, goes on working. That is what envelope encryption is for.
    //
    // It is also the one operation that overwrites the only PIN copy of the key. If the new copy
    // were bad, nobody would find out until the next launch, when no PIN opens the vault and
    // nothing can be done about it. So the new copy is opened first, the way an unlock would open
    // it, and only a copy that gives back the same passphrase is allowed to replace the old one.
    /**
     * Wraps [passphrase] under [newPin] in place of the current PIN.
     *
     * @return false if that did not work, in which case the current PIN still opens the vault.
     */
    suspend fun changePin(passphrase: ByteArray, newPin: String): Boolean =
        withContext(dispatcher) {
            try {
                val salt = newSalt()
                val record = wrapWithPin(passphrase, newPin, salt)
                opens(record, newPin, salt, passphrase) &&
                    store.writePinWrapping(record, salt.toBase64())
            } catch (_: GeneralSecurityException) {
                false
            } catch (_: ProviderException) {
                // What the Keystore throws when the fault is in the phone and not in the request.
                false
            }
        }

    /**
     * Attempts a PIN unlock.
     *
     * @return the passphrase, or null if the PIN was wrong. There is no separate "verify" step:
     * AES-GCM authenticates its own ciphertext, so a wrong PIN fails the tag check and this returns
     * null. Storing a password hash to compare against would be a second, redundant secret.
     */
    suspend fun unlockWithPin(pin: String): ByteArray? = withContext(dispatcher) {
        val record = store.readPinWrappedPassphrase() ?: return@withContext null
        val salt = store.readPinSalt()?.fromBase64() ?: return@withContext null

        try {
            unwrapWithPin(record, pin, salt)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * A Cipher primed to unwrap the biometric copy, to be handed to BiometricPrompt.
     *
     * Returned locked: the Keystore refuses to let it do any work until the prompt reports a
     * matching fingerprint. Null means biometric unlock is unavailable -- never enrolled, or the
     * key was invalidated by an enrolment change, in which case the stale record is dropped so the
     * UI stops offering a path that cannot work.
     */
    suspend fun biometricUnlockCipher(): Cipher? = withContext(dispatcher) {
        if (!hasBiometricUnlock()) return@withContext null
        try {
            val privateKey = keyProvider.getAuthBoundPrivateKey() ?: return@withContext null
            Cipher.getInstance(RSA_TRANSFORMATION)
                .apply { init(Cipher.DECRYPT_MODE, privateKey, oaepParameters()) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            discardBiometricUnlock()
            null
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    /**
     * Completes a biometric unlock with the cipher BiometricPrompt has just authenticated.
     *
     * @return the passphrase, or null if the record could not be unwrapped.
     */
    suspend fun unlockWithBiometric(authenticatedCipher: Cipher): ByteArray? =
        withContext(dispatcher) {
            val record = store.readBiometricWrappedPassphrase() ?: return@withContext null
            try {
                authenticatedCipher.doFinal(record.fromBase64())
            } catch (_: GeneralSecurityException) {
                null
            }
        }

    /** Drops the biometric copy, leaving the PIN as the only way in. */
    fun discardBiometricUnlock() {
        store.clearBiometricWrappedPassphrase()
        keyProvider.deleteAuthBoundKey()
    }

    /**
     * Stores the biometric copy of [passphrase] if there is not already a usable one.
     *
     * Called after every successful PIN unlock, which makes the biometric path self-healing in
     * three situations that would otherwise leave it permanently broken: the user had no
     * fingerprint enrolled when the vault was created and added one later; the auth-bound key was
     * invalidated by an enrolment change and the stale record discarded; or -- as actually happened
     * -- a record was written by a build whose OAEP parameters could not be decrypted back.
     * Re-enrolling is free here because the passphrase is already in hand and wrapping needs no
     * prompt.
     */
    fun ensureBiometricEnrolled(passphrase: ByteArray) {
        if (!hasBiometricUnlock()) enrolBiometric(passphrase)
    }

    /**
     * Stores the biometric copy of [passphrase].
     *
     * Needs no prompt: the auth-bound key is a key *pair*, and encrypting uses the public half,
     * which carries no authentication requirement. Only the later decrypt does.
     */
    private fun enrolBiometric(passphrase: ByteArray) {
        try {
            val cipher = Cipher.getInstance(RSA_TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, keyProvider.getOrCreateAuthBoundPublicKey(), oaepParameters())
            }
            store.writeBiometricWrappedPassphrase(cipher.doFinal(passphrase).toBase64())
        } catch (_: Exception) {
            // Deliberately broad. Biometric unlock is a convenience layered on top of the PIN, so
            // nothing here may prevent the vault from being created. A device with no enrolled
            // fingerprint throws InvalidAlgorithmParameterException, but OEM Keystore
            // implementations are a well-known source of surprise ProviderExceptions and
            // IllegalStateExceptions, and any of them would otherwise abort setPin() and leave the
            // user unable to create a vault at all. Failing to enrol costs a shortcut; failing to
            // create the vault costs the app.
            store.clearBiometricWrappedPassphrase()
        }
    }

    private fun wrapWithPin(passphrase: ByteArray, pin: String, salt: ByteArray): String {
        val pinKey = derivePinKey(pin, salt)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, pinKey) }
        val inner = EncryptedPayload(iv = cipher.iv, ciphertext = cipher.doFinal(passphrase))

        // The inner blob is then sealed by the device-bound key, so it cannot be attacked off-device.
        return keystoreManager.encrypt(inner.toBase64String().toByteArray()).toBase64String()
    }

    private fun unwrapWithPin(record: String, pin: String, salt: ByteArray): ByteArray {
        // Outer layer first: device-bound, no user authentication involved.
        val inner = keystoreManager.decrypt(EncryptedPayload.fromBase64String(record))
        // Inner layer: only the right PIN derives a key whose GCM tag check passes.
        val payload = EncryptedPayload.fromBase64String(String(inner))
        val pinKey = derivePinKey(pin, salt)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, pinKey, javax.crypto.spec.GCMParameterSpec(TAG_BITS, payload.iv))
        }
        return cipher.doFinal(payload.ciphertext)
    }

    /** Whether [record] really gives back [passphrase]. */
    private fun opens(record: String, pin: String, salt: ByteArray, passphrase: ByteArray): Boolean {
        val unwrapped = unwrapWithPin(record, pin, salt)
        return unwrapped.contentEquals(passphrase).also { unwrapped.fill(0) }
    }

    private fun newSalt(): ByteArray =
        ByteArray(SALT_SIZE_BYTES).also { SecureRandom().nextBytes(it) }

    /**
     * PBKDF2 turns the PIN into an AES key.
     *
     * 100,000 iterations is a deliberate cost multiplier: it applies once to the legitimate unlock
     * and once to every one of an attacker's guesses. It cannot rescue a 4-digit keyspace on its
     * own -- the device binding and the lockout do that -- but it is the third layer of the same
     * defence, and it is what makes a longer PIN meaningfully more expensive to attack.
     */
    private fun derivePinKey(pin: String, salt: ByteArray): SecretKey {
        val characters = pin.toCharArray()
        val spec = PBEKeySpec(characters, salt, PBKDF2_ITERATIONS, KEY_SIZE_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
            characters.fill(' ')
        }
    }

    /**
     * OAEP parameters, stated explicitly because the two sides of this wrapping disagree by default.
     *
     * The passphrase is encrypted by a public key extracted into software and decrypted inside the
     * Keystore -- two different RSA implementations. "OAEPWithSHA-256AndMGF1Padding" names only the
     * *label* digest and leaves MGF1 to the provider, and the two providers pick differently:
     * Conscrypt uses MGF1-SHA256, AndroidKeyStore uses MGF1-SHA1. Encrypting with one and
     * decrypting with the other fails at unwrap time, *after* a perfectly good fingerprint, which
     * is what surfaced to the user as "Biometric unlock unavailable -- use your PIN".
     *
     * SHA-1 rather than SHA-256 for MGF1 because that is what the Keystore actually implements:
     * asking it for MGF1-SHA256 is rejected outright at Cipher.init with InvalidKeyException,
     * since authorising a non-default MGF1 digest needs setMgf1Digests, which is API 35+ and this
     * app is minSdk 29. MGF1-SHA1 is not a weakness -- OAEP's mask generation does not need
     * collision resistance, and the label digest is still SHA-256. AuthBoundKeyTest pins this
     * whole contract so it cannot silently drift again.
     */
    private fun oaepParameters() = OAEPParameterSpec(
        "SHA-256",
        "MGF1",
        MGF1ParameterSpec.SHA1,
        PSource.PSpecified.DEFAULT,
    )

    private fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)

    private fun String.fromBase64(): ByteArray = Base64.getDecoder().decode(this)

    companion object {
        /** 32 bytes = 256 bits, matching the master key strength. */
        private const val PASSPHRASE_SIZE_BYTES = 32
        private const val SALT_SIZE_BYTES = 16
        private const val KEY_SIZE_BITS = 256
        private const val TAG_BITS = 128

        // In Android's crypto providers since API 26, comfortably below this project's minSdk 29.
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val PBKDF2_ITERATIONS = 100_000

        private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val RSA_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
    }
}
