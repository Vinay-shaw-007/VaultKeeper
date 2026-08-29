package com.vaultkeeper.app.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.PrivateKey
import java.security.PublicKey
import javax.crypto.spec.SecretKeySpec

/**
 * JVM unit test -- runs under `gradlew test`, no device or emulator required.
 *
 * Possible only because the Keystore, the storage and the file erasure are all interfaces. What is
 * substituted is the key source and the preferences file; the PBKDF2 derivation, the double
 * wrapping and the GCM tag checks under test are the exact production code paths, since SunJCE and
 * Android's provider implement the same contracts.
 *
 * The property that matters most here is the one the old hash-comparison design could not have:
 * a wrong PIN does not merely "fail a check", it fails to produce the vault passphrase at all.
 */
class PinManagerTest {

    private class InMemoryVaultKeyStore : VaultKeyStore {
        var pinWrapped: String? = null
        var salt: String? = null
        var biometricWrapped: String? = null
        private var attempts = 0

        override fun readPinWrappedPassphrase(): String? = pinWrapped
        override fun writePinWrappedPassphrase(record: String) { pinWrapped = record }
        override fun readPinSalt(): String? = salt
        override fun writePinSalt(salt: String) { this.salt = salt }
        override fun readBiometricWrappedPassphrase(): String? = biometricWrapped
        override fun writeBiometricWrappedPassphrase(record: String) { biometricWrapped = record }
        override fun clearBiometricWrappedPassphrase() { biometricWrapped = null }
        override fun readFailedAttempts(): Int = attempts
        override fun writeFailedAttempts(count: Int) { attempts = count }
        override fun clear() {
            pinWrapped = null; salt = null; biometricWrapped = null; attempts = 0
        }
    }

    private val store = InMemoryVaultKeyStore()
    private val session = VaultSession()
    private var erasedDatabases = 0

    private val passphraseProvider = VaultPassphraseProvider(
        store = store,
        fileEraser = { erasedDatabases++ },
        keystoreManager = KeystoreManager(FakeKeyProvider()),
        keyProvider = FakeKeyProvider(),
        dispatcher = Dispatchers.Unconfined,
    )

    private val pinManager = PinManager(passphraseProvider, store, session)

    @Test
    fun `the correct PIN unlocks the vault and yields the passphrase`() = runTest {
        pinManager.setPin("1234")
        val created = session.requirePassphrase().copyOf()
        session.lock()

        assertTrue(pinManager.verifyPin("1234"))

        // Not merely "the check passed" -- the same 32 bytes came back out of the wrapping.
        assertArrayEquals(created, session.requirePassphrase())
    }

    @Test
    fun `a wrong PIN leaves the vault locked`() = runTest {
        pinManager.setPin("1234")
        session.lock()

        assertFalse(pinManager.verifyPin("4321"))
        assertFalse(pinManager.verifyPin("12345"))
        assertFalse(pinManager.verifyPin(""))

        // The point of the redesign: a failed unlock produces no passphrase, so there is no
        // boolean an attacker could flip to reach the data.
        assertFalse(session.isUnlocked)
    }

    @Test
    fun `isPinSet reports whether a vault exists`() = runTest {
        assertFalse(pinManager.isPinSet())

        pinManager.setPin("1234")

        assertTrue(pinManager.isPinSet())
    }

    @Test
    fun `a PIN shorter than the minimum is refused and no vault is created`() = runTest {
        assertFalse(pinManager.setPin("123"))

        assertNull(store.pinWrapped)
        assertFalse(pinManager.isPinSet())
        assertFalse(session.isUnlocked)
    }

    @Test
    fun `creating a vault erases any database the old passphrase had encrypted`() = runTest {
        pinManager.setPin("1234")

        // Otherwise SQLCipher would reject the leftover file on every launch.
        assertEquals(1, erasedDatabases)
    }

    @Test
    fun `the stored record is neither the PIN nor the passphrase`() = runTest {
        pinManager.setPin("1234")

        val record = requireNotNull(store.pinWrapped)
        assertFalse(record.contains("1234"))
        assertNotEquals(
            java.util.Base64.getEncoder().encodeToString(session.requirePassphrase()),
            record,
        )
    }

    @Test
    fun `the same PIN produces a different record every time a vault is created`() = runTest {
        pinManager.setPin("1234")
        val first = store.pinWrapped

        pinManager.setPin("1234")
        val second = store.pinWrapped

        // A fresh salt and fresh GCM IVs at both wrapping layers.
        assertNotEquals(first, second)
        assertTrue(pinManager.verifyPin("1234"))
    }

    @Test
    fun `biometric unlock is simply unavailable when the hardware is not`() = runTest {
        pinManager.setPin("1234")

        // The JVM fake cannot produce an auth-bound key, and that must not break the PIN path.
        assertNull(store.biometricWrapped)
        assertNull(pinManager.biometricUnlockCipher())
        assertTrue(pinManager.verifyPin("1234"))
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
