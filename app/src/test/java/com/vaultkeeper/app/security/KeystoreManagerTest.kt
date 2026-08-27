package com.vaultkeeper.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec

/**
 * JVM unit test -- runs under `gradlew test`, no device or emulator required.
 *
 * This is possible only because [KeystoreManager] takes a [KeyProvider] rather than reaching for
 * the Android Keystore itself. There is no AndroidKeyStore provider on a JVM, so a test that used
 * the real one would have to be instrumented. What is substituted here is the *key source* only:
 * the transformation, IV handling and GCM tag verification under test are the exact production
 * code paths, because SunJCE and AndroidKeyStore implement the same AES/GCM/NoPadding contract.
 *
 * The hardware-backed path -- key generation in the TEE, StrongBox fallback, non-exportability --
 * cannot be exercised here by definition and is covered by KeystoreManagerInstrumentedTest.
 */
class KeystoreManagerTest {

    /** In-memory stand-in for the Android Keystore. Exportable, which is exactly what the real one is not. */
    private class FakeKeyProvider : KeyProvider {
        private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        override fun getOrCreateKey() = key
        override fun hasKey() = true
        override fun deleteKey() = Unit
    }

    private val keystoreManager = KeystoreManager(FakeKeyProvider())

    @Test
    fun `encrypt then decrypt returns the original plaintext`() {
        val plaintext = "correct horse battery staple".toByteArray()

        val decrypted = keystoreManager.decrypt(keystoreManager.encrypt(plaintext))

        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun `encrypting the same plaintext twice produces different ciphertext`() {
        val plaintext = "vault master passphrase".toByteArray()

        val first = keystoreManager.encrypt(plaintext)
        val second = keystoreManager.encrypt(plaintext)

        // A fresh IV per operation is what prevents an observer from spotting that two stored
        // values are identical. Equal ciphertexts here would mean the IV was being reused.
        assertNotEquals(first.iv.toList(), second.iv.toList())
        assertNotEquals(first.ciphertext.toList(), second.ciphertext.toList())
    }

    @Test
    fun `tampering with the ciphertext is detected instead of returning garbage`() {
        val payload = keystoreManager.encrypt("sensitive".toByteArray())
        payload.ciphertext[0] = (payload.ciphertext[0].toInt() xor 0x01).toByte()

        // This is the property AES-CBC would not give us: the modification is rejected outright
        // rather than decrypting into attacker-influenced bytes.
        assertThrows(AEADBadTagException::class.java) { keystoreManager.decrypt(payload) }
    }

    @Test
    fun `payload survives the base64 round trip used for storage`() {
        val payload = keystoreManager.encrypt("stored in one TEXT column".toByteArray())

        val restored = EncryptedPayload.fromBase64String(payload.toBase64String())

        assertEquals(payload, restored)
        assertArrayEquals("stored in one TEXT column".toByteArray(), keystoreManager.decrypt(restored))
    }

    @Test
    fun `malformed stored payload is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedPayload.fromBase64String("not-a-valid-payload")
        }
    }
}
