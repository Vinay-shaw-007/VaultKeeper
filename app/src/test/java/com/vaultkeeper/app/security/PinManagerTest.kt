package com.vaultkeeper.app.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

/**
 * JVM unit test -- runs under `gradlew test`, no device or emulator required.
 *
 * Possible only because PinManager takes its Keystore and its storage as interfaces. What is
 * substituted is the key source and the preferences file; the PBKDF2 derivation, the salt handling
 * and the constant-time comparison under test are the exact production code paths, since SunJCE and
 * Android's provider implement the same PBKDF2WithHmacSHA256 contract.
 *
 * Dispatchers.Unconfined rather than a test dispatcher: the derivation is synchronous CPU work with
 * no delays in it, so running it inline keeps the assertions immediately after the call.
 */
class PinManagerTest {

    /** In-memory stand-in for the Android Keystore. Exportable, which the real one is not. */
    private class FakeKeyProvider : KeyProvider {
        private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        override fun getOrCreateKey() = key
        override fun hasKey() = true
        override fun deleteKey() = Unit
    }

    private class InMemoryPinStore : PinStore {
        var record: String? = null
        private var attempts = 0
        override fun readRecord(): String? = record
        override fun writeRecord(record: String) { this.record = record }
        override fun clearRecord() { record = null }
        override fun readFailedAttempts(): Int = attempts
        override fun writeFailedAttempts(count: Int) { attempts = count }
    }

    private val store = InMemoryPinStore()
    private val pinManager = PinManager(
        pinStore = store,
        keystoreManager = KeystoreManager(FakeKeyProvider()),
        dispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun `verifyPin returns true for the PIN that was set`() = runTest {
        pinManager.setPin("1234")

        assertTrue(pinManager.verifyPin("1234"))
    }

    @Test
    fun `verifyPin returns false for a wrong PIN`() = runTest {
        pinManager.setPin("1234")

        assertFalse(pinManager.verifyPin("4321"))
        assertFalse(pinManager.verifyPin("12345"))
        assertFalse(pinManager.verifyPin(""))
    }

    @Test
    fun `isPinSet reports whether a PIN exists`() = runTest {
        assertFalse(pinManager.isPinSet())

        pinManager.setPin("1234")

        assertTrue(pinManager.isPinSet())
    }

    @Test
    fun `a PIN shorter than the minimum is refused and nothing is stored`() = runTest {
        assertFalse(pinManager.setPin("123"))

        assertNull(store.record)
        assertFalse(pinManager.isPinSet())
    }

    @Test
    fun `verifyPin returns false when no PIN has been set`() = runTest {
        assertFalse(pinManager.verifyPin("1234"))
    }

    @Test
    fun `the same PIN stored twice produces a different record`() = runTest {
        pinManager.setPin("1234")
        val first = store.record

        pinManager.setPin("1234")
        val second = store.record

        // A fresh salt per PIN, on top of a fresh GCM IV per encryption. Equal records would mean
        // one precomputed table could attack every install of the app at once.
        assertNotEquals(first, second)
        assertTrue(pinManager.verifyPin("1234"))
    }

    @Test
    fun `the raw PIN does not appear in the stored record`() = runTest {
        pinManager.setPin("1234")

        assertFalse(requireNotNull(store.record).contains("1234"))
    }

    @Test
    fun `failed attempts accumulate and a success clears them`() = runTest {
        pinManager.setPin("1234")

        repeat(3) { pinManager.verifyPin("0000") }
        assertEquals(3, pinManager.failedAttempts)

        pinManager.verifyPin("1234")
        assertEquals(0, pinManager.failedAttempts)
    }
}
