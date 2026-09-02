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
        pinManager.setPin("142857")
        val created = session.requirePassphrase().copyOf()
        session.lock()

        assertTrue(pinManager.verifyPin("142857"))

        // Not merely "the check passed" -- the same 32 bytes came back out of the wrapping.
        assertArrayEquals(created, session.requirePassphrase())
    }

    @Test
    fun `a wrong PIN leaves the vault locked`() = runTest {
        pinManager.setPin("142857")
        session.lock()

        assertFalse(pinManager.verifyPin("758241"))
        assertFalse(pinManager.verifyPin("1428570"))
        assertFalse(pinManager.verifyPin(""))

        // The point of the redesign: a failed unlock produces no passphrase, so there is no
        // boolean an attacker could flip to reach the data.
        assertFalse(session.isUnlocked)
    }

    @Test
    fun `isPinSet reports whether a vault exists`() = runTest {
        assertFalse(pinManager.isPinSet())

        pinManager.setPin("142857")

        assertTrue(pinManager.isPinSet())
    }

    @Test
    fun `a PIN shorter than the minimum is refused and no vault is created`() = runTest {
        assertFalse(pinManager.setPin("12345"))

        assertNull(store.pinWrapped)
        assertFalse(pinManager.isPinSet())
        assertFalse(session.isUnlocked)
    }

    @Test
    fun `creating a vault erases any database the old passphrase had encrypted`() = runTest {
        pinManager.setPin("142857")

        // Otherwise SQLCipher would reject the leftover file on every launch.
        assertEquals(1, erasedDatabases)
    }

    @Test
    fun `the stored record is neither the PIN nor the passphrase`() = runTest {
        pinManager.setPin("142857")

        val record = requireNotNull(store.pinWrapped)
        assertFalse(record.contains("142857"))
        assertNotEquals(
            java.util.Base64.getEncoder().encodeToString(session.requirePassphrase()),
            record,
        )
    }

    @Test
    fun `the same PIN produces a different record every time a vault is created`() = runTest {
        pinManager.setPin("142857")
        val first = store.pinWrapped

        pinManager.setPin("142857")
        val second = store.pinWrapped

        // A fresh salt and fresh GCM IVs at both wrapping layers.
        assertNotEquals(first, second)
        assertTrue(pinManager.verifyPin("142857"))
    }

    @Test
    fun `biometric unlock is simply unavailable when the hardware is not`() = runTest {
        pinManager.setPin("142857")

        // The JVM fake cannot produce an auth-bound key, and that must not break the PIN path.
        assertNull(store.biometricWrapped)
        assertNull(pinManager.biometricUnlockCipher())
        assertTrue(pinManager.verifyPin("142857"))
    }

    @Test
    fun `failed attempts accumulate and a success clears them`() = runTest {
        pinManager.setPin("142857")

        repeat(3) { pinManager.verifyPin("000000") }
        assertEquals(3, pinManager.failedAttempts)

        pinManager.verifyPin("142857")
        assertEquals(0, pinManager.failedAttempts)
    }

    @Test
    fun `a vault created under an older, lower minimum still unlocks`() = runTest {
        // createVault rather than setPin, because that is exactly what an older build's setPin
        // did: the length check is policy applied on the way in, and the vault it produced stores
        // no record of how long the PIN was -- only a blob that PIN unwraps.
        passphraseProvider.createVault(FOUR_DIGIT_PIN)
        session.lock()

        // So raising MIN_PIN_LENGTH must not be able to strand this vault. If the unlock floor
        // ever tracks the creation policy, the owner is locked out of their own data with no
        // error that explains why and no recovery short of wiping it.
        assertTrue(FOUR_DIGIT_PIN.length >= PinManager.MIN_UNLOCK_PIN_LENGTH)
        assertTrue(pinManager.verifyPin(FOUR_DIGIT_PIN))

        // And the policy really is the stricter of the two, or this test proves nothing.
        assertTrue(PinManager.MIN_UNLOCK_PIN_LENGTH < PinManager.MIN_PIN_LENGTH)
        assertFalse(pinManager.setPin(FOUR_DIGIT_PIN))
    }

    private companion object {
        const val FOUR_DIGIT_PIN = "1234"
    }
}
