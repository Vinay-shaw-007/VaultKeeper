package com.vaultkeeper.app.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test -- requires a device or emulator, runs under `connectedDebugAndroidTest`.
 *
 * This covers what KeystoreManagerTest structurally cannot: the real AndroidKeyStore provider, key
 * generation with the StrongBox fallback, and the non-exportability guarantee the whole design
 * rests on. A dedicated alias is used so the test never touches the production vault key.
 */
@RunWith(AndroidJUnit4::class)
class KeystoreManagerInstrumentedTest {

    private val keyProvider = AndroidKeystoreKeyProvider(alias = TEST_ALIAS)
    private val keystoreManager = KeystoreManager(keyProvider)

    @Before
    fun clearKey() = keyProvider.deleteKey()

    @After
    fun removeKey() = keyProvider.deleteKey()

    @Test
    fun encryptThenDecryptRoundTripsThroughHardwareKeystore() {
        val plaintext = "vault passphrase material".toByteArray()

        val decrypted = keystoreManager.decrypt(keystoreManager.encrypt(plaintext))

        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun keyMaterialCannotBeExtractedFromTheKeystore() {
        val key = keyProvider.getOrCreateKey()

        // The assertion that justifies the whole key-wrapping design: there are no key bytes to
        // hash or copy, so a passphrase cannot be derived from the key itself.
        assertNull(key.encoded)
    }

    @Test
    fun keyIsCreatedOnFirstUseAndPersists() {
        assertFalse(keyProvider.hasKey())

        keyProvider.getOrCreateKey()

        assertTrue(keyProvider.hasKey())
        // A second call must return the same key, not silently mint a new one -- that would orphan
        // every value already encrypted with the first.
        val payload = keystoreManager.encrypt("stable".toByteArray())
        assertArrayEquals("stable".toByteArray(), keystoreManager.decrypt(payload))
    }

    private companion object {
        const val TEST_ALIAS = "vault_master_key_instrumented_test"
    }
}
