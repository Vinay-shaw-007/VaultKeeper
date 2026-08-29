package com.vaultkeeper.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

/**
 * Pins down the exact contract the biometric unlock depends on.
 *
 * The biometric path encrypts with a public key extracted into software and decrypts inside the
 * Keystore. Those are two different RSA implementations, and if they disagree about OAEP
 * parameters the unwrap fails *after* a successful fingerprint -- which surfaces to the user as
 * "biometric unlock unavailable" with no clue why. This test makes that disagreement a build
 * failure instead of a mystery.
 *
 * It needs no fingerprint: the round trip is checked with an identically configured key that has
 * the authentication requirement switched off, so only the padding contract is under test.
 */
@RunWith(AndroidJUnit4::class)
class AuthBoundKeyTest {

    private val keyStore: KeyStore
        get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @After
    fun tearDown() {
        val store = keyStore
        listOf(PLAIN_ALIAS, AUTH_ALIAS).forEach { if (store.containsAlias(it)) store.deleteEntry(it) }
    }

    private fun generate(alias: String, requireAuth: Boolean) {
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setKeySize(2048)

        if (requireAuth) {
            builder.setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }

        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
            .apply { initialize(builder.build()) }
            .generateKeyPair()
    }

    /** Exactly how VaultPassphraseProvider obtains the encrypting key. */
    private fun softwarePublicKey(alias: String) =
        keyStore.getCertificate(alias).publicKey.let { fromKeystore ->
            KeyFactory.getInstance(fromKeystore.algorithm)
                .generatePublic(X509EncodedKeySpec(fromKeystore.encoded))
        }

    @Test
    fun softwareEncryptionAndKeystoreDecryptionAgreeOnOaepParameters() {
        generate(PLAIN_ALIAS, requireAuth = false)
        val secret = ByteArray(32) { it.toByte() }

        val encrypted = Cipher.getInstance(TRANSFORMATION).run {
            init(Cipher.ENCRYPT_MODE, softwarePublicKey(PLAIN_ALIAS), oaepParameters())
            doFinal(secret)
        }

        val decrypted = Cipher.getInstance(TRANSFORMATION).run {
            init(Cipher.DECRYPT_MODE, keyStore.getKey(PLAIN_ALIAS, null) as PrivateKey, oaepParameters())
            doFinal(encrypted)
        }

        // If this fails with BadPaddingException the two providers are using different MGF1
        // digests, and biometric unlock can never work no matter how good the fingerprint is.
        assertArrayEquals(secret, decrypted)
    }

    @Test
    fun theAuthBoundKeyCanBePreparedButRefusesToDecryptWithoutAFingerprint() {
        generate(AUTH_ALIAS, requireAuth = true)
        val encrypted = Cipher.getInstance(TRANSFORMATION).run {
            init(Cipher.ENCRYPT_MODE, softwarePublicKey(AUTH_ALIAS), oaepParameters())
            doFinal(ByteArray(32))
        }

        // init() must succeed without auth -- that is what produces the locked Cipher handed to
        // BiometricPrompt. If this threw, biometricUnlockCipher() would return null and the prompt
        // would run with no CryptoObject at all.
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, keyStore.getKey(AUTH_ALIAS, null) as PrivateKey, oaepParameters())
        }

        // ...and the actual decryption must be refused by the Keystore, in the TEE, with no
        // fingerprint. This is the assertion that proves the gate is real rather than app-side.
        //
        // The refusal arrives as IllegalBlockSizeException wrapping a KeyStoreException rather than
        // as UserNotAuthenticatedException, so the cause chain is what gets asserted -- checking
        // the class alone would either be wrong or would have to be loosened to "anything threw",
        // which would still pass if the Keystore handed the plaintext over.
        val refusal = assertThrows(GeneralSecurityException::class.java) { cipher.doFinal(encrypted) }

        val reasons = generateSequence(refusal as Throwable) { it.cause }.map { it.toString() }
        assertTrue(
            "decryption must be refused for lack of authentication, but was: ${reasons.toList()}",
            reasons.any { it.contains("not authenticated", ignoreCase = true) },
        )
    }

    private fun oaepParameters() = javax.crypto.spec.OAEPParameterSpec(
        "SHA-256",
        "MGF1",
        java.security.spec.MGF1ParameterSpec.SHA1,
        javax.crypto.spec.PSource.PSpecified.DEFAULT,
    )

    private companion object {
        const val PLAIN_ALIAS = "diagnostic_plain_rsa_key"
        const val AUTH_ALIAS = "diagnostic_auth_rsa_key"
        const val TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
    }
}
