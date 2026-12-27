package com.vaultkeeper.app.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.SecretKey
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

    private val store = InMemoryVaultKeyStore()
    private val session = VaultSession()
    private var erasedDatabases = 0

    /** Time since boot. A reboot is this going back to zero. */
    private var now = 1_000_000L

    private val passphraseProvider = VaultPassphraseProvider(
        store = store,
        fileEraser = { erasedDatabases++ },
        keystoreManager = KeystoreManager(FakeKeyProvider()),
        keyProvider = FakeKeyProvider(),
        dispatcher = Dispatchers.Unconfined,
    )

    private val pinManager = pinManager()

    /** Another one over the same store is the app having been killed and started again. */
    private fun pinManager() = PinManager(passphraseProvider, store, session, elapsedMillis = { now })

    @Test
    fun `the correct PIN unlocks the vault and yields the passphrase`() = runTest {
        pinManager.setPin("142857")
        val created = session.copyPassphrase()
        session.lock()

        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))

        // Not merely "the check passed" -- the same 32 bytes came back out of the wrapping.
        assertArrayEquals(created, session.copyPassphrase())
    }

    @Test
    fun `a wrong PIN leaves the vault locked`() = runTest {
        pinManager.setPin("142857")
        session.lock()

        assertTrue(pinManager.verifyPin("758241") is PinResult.Wrong)
        assertTrue(pinManager.verifyPin("1428570") is PinResult.Wrong)
        assertTrue(pinManager.verifyPin("") is PinResult.Wrong)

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

        assertNull(store.readPinWrappedPassphrase())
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

        val record = requireNotNull(store.readPinWrappedPassphrase())
        assertFalse(record.contains("142857"))
        assertNotEquals(
            java.util.Base64.getEncoder().encodeToString(session.copyPassphrase()),
            record,
        )
    }

    @Test
    fun `the same PIN produces a different record every time a vault is created`() = runTest {
        pinManager.setPin("142857")
        val first = store.readPinWrappedPassphrase()

        pinManager.setPin("142857")
        val second = store.readPinWrappedPassphrase()

        // A fresh salt and fresh GCM IVs at both wrapping layers.
        assertNotEquals(first, second)
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `biometric unlock is simply unavailable when the hardware is not`() = runTest {
        pinManager.setPin("142857")

        // The JVM fake cannot produce an auth-bound key, and that must not break the PIN path.
        assertNull(store.readBiometricWrappedPassphrase())
        assertNull(pinManager.biometricUnlockCipher())
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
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
        assertEquals(PinResult.Unlocked, pinManager.verifyPin(FOUR_DIGIT_PIN))

        // And the policy really is the stricter of the two, or this test proves nothing.
        assertTrue(PinManager.MIN_UNLOCK_PIN_LENGTH < PinManager.MIN_PIN_LENGTH)
        assertFalse(pinManager.setPin(FOUR_DIGIT_PIN))
    }

    // ---- Guessing ---------------------------------------------------------------------------

    private suspend fun failRound() = repeat(5) { pinManager.verifyPin("000000") }

    @Test
    fun `the fifth wrong PIN starts a wait, and says how many are left until then`() = runTest {
        pinManager.setPin("142857")

        val results = List(5) { pinManager.verifyPin("000000") }

        assertEquals(
            listOf(4, 3, 2, 1).map { PinResult.Wrong(attemptsLeft = it) } + PinResult.LockedOut,
            results,
        )
        assertEquals(30_000L, pinManager.lockoutRemainingMillis())
    }

    @Test
    fun `the right PIN is refused during a wait and accepted after it`() = runTest {
        pinManager.setPin("142857")
        session.lock()
        failRound()

        now += 29_999
        assertEquals(PinResult.LockedOut, pinManager.verifyPin("142857"))
        assertFalse(session.isUnlocked)

        now += 1
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `every round of wrong PINs is followed by a longer wait, up to an hour`() = runTest {
        pinManager.setPin("142857")

        val waits = List(7) {
            failRound()
            pinManager.lockoutRemainingMillis().also { now += it }
        }

        // Serving a wait used to clear the count, so this was thirty seconds forever.
        assertEquals(listOf(30L, 60, 300, 900, 3_600, 3_600, 3_600).map { it * 1_000 }, waits)
    }

    @Test
    fun `guessing every six-digit PIN takes over twenty years`() {
        // The figure in PinManager's own comments. They once said seven years, and it was 69 days.
        val millis = (1..1_000_000).sumOf { PinManager.waitAfter(it) }

        assertEquals(22, millis / (365L * 24 * 60 * 60 * 1_000))
    }

    @Test
    fun `opening the vault clears the count, so the next mistake starts from the beginning`() = runTest {
        pinManager.setPin("142857")
        failRound()
        now += 30_000
        pinManager.verifyPin("142857")

        failRound()

        assertEquals(30_000L, pinManager.lockoutRemainingMillis())
    }

    @Test
    fun `killing the app does not shorten a wait`() = runTest {
        pinManager.setPin("142857")
        failRound()
        now += 10_000

        val restarted = pinManager()

        assertEquals(20_000L, restarted.lockoutRemainingMillis())
        assertEquals(PinResult.LockedOut, restarted.verifyPin("142857"))
    }

    @Test
    fun `restarting the phone starts the wait again rather than ending it`() = runTest {
        pinManager.setPin("142857")
        failRound()

        // The clock is back near zero, and the stored end of the wait is far in its future.
        now = 5_000
        assertEquals(30_000L, pinManager.lockoutRemainingMillis())

        // And it does end: it is not measured against the old clock from here on.
        now += 30_000
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `a wait that has been served does not come back when the phone restarts`() = runTest {
        pinManager.setPin("142857")
        failRound()
        now += 30_000
        assertEquals(0L, pinManager.lockoutRemainingMillis())

        now = 5_000

        assertEquals(0L, pinManager.lockoutRemainingMillis())
        // The five attempts are still held against whoever it was, though.
        failRound()
        assertEquals(60_000L, pinManager.lockoutRemainingMillis())
    }

    @Test
    fun `two PINs entered at once are checked one after the other`() = runTest {
        // On a dispatcher that really does put each check off until later, so that the two overlap.
        val provider = VaultPassphraseProvider(
            store = store,
            fileEraser = { },
            keystoreManager = KeystoreManager(FakeKeyProvider()),
            keyProvider = FakeKeyProvider(),
            dispatcher = StandardTestDispatcher(testScheduler),
        )
        val pinManager = PinManager(provider, store, session, elapsedMillis = { now })
        pinManager.setPin("142857")
        repeat(4) { pinManager.verifyPin("000000") }

        // One attempt left, and two callers after it. Both reading the count before either writes
        // it would let both through.
        val results = listOf(
            async { pinManager.verifyPin("000000") },
            async { pinManager.verifyPin("142857") },
        ).awaitAll()

        assertEquals(listOf(PinResult.LockedOut, PinResult.LockedOut), results)
    }

    @Test
    fun `after a change the new PIN opens the same vault and the old one does not`() = runTest {
        pinManager.setPin("142857")
        val passphrase = session.copyPassphrase()

        assertTrue(pinManager.changePin("758241"))
        session.lock()

        assertTrue(pinManager.verifyPin("142857") is PinResult.Wrong)
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("758241"))
        // The same key, so the database it opens is untouched.
        assertArrayEquals(passphrase, session.copyPassphrase())
        assertEquals(1, erasedDatabases)
    }

    @Test
    fun `changing the PIN gives it a new salt and leaves the fingerprint copy alone`() = runTest {
        pinManager.setPin("142857")
        store.writeBiometricWrappedPassphrase("sealed by the fingerprint key")
        val salt = store.readPinSalt()

        pinManager.changePin("758241")

        assertNotEquals(salt, store.readPinSalt())
        assertEquals("sealed by the fingerprint key", store.readBiometricWrappedPassphrase())
    }

    @Test
    fun `a new PIN that is too short changes nothing`() = runTest {
        pinManager.setPin("142857")

        assertFalse(pinManager.changePin("75824"))
        session.lock()

        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `a locked vault cannot be given a new PIN`() = runTest {
        pinManager.setPin("142857")
        session.lock()

        assertFalse(pinManager.changePin("758241"))

        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `a change that cannot be stored leaves the old PIN working`() = runTest {
        pinManager.setPin("142857")
        store.full = true

        assertFalse(pinManager.changePin("758241"))
        session.lock()

        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `a new copy that would not open is never stored`() = runTest {
        // A Keystore that seals with one key and opens with another. The write would succeed, and
        // without the check nobody would know until no PIN opened the vault.
        val keys = MisfiringKeyProvider()
        val provider = VaultPassphraseProvider(
            store = store,
            fileEraser = { },
            keystoreManager = KeystoreManager(keys),
            keyProvider = keys,
            dispatcher = Dispatchers.Unconfined,
        )
        val pinManager = PinManager(provider, store, session, elapsedMillis = { now })
        pinManager.setPin("142857")
        val record = store.readPinWrappedPassphrase()

        keys.misfireOnce = true
        assertFalse(pinManager.changePin("758241"))
        session.lock()

        assertEquals(record, store.readPinWrappedPassphrase())
        assertEquals(PinResult.Unlocked, pinManager.verifyPin("142857"))
    }

    @Test
    fun `a vault that cannot be stored is not opened either`() = runTest {
        store.full = true

        assertFalse(pinManager.setPin("142857"))

        // Open, it would take passwords that nothing could read after the next restart.
        assertFalse(session.isUnlocked)
        assertFalse(pinManager.isPinSet())
    }

    private class MisfiringKeyProvider(
        private val real: KeyProvider = FakeKeyProvider(),
    ) : KeyProvider by real {
        var misfireOnce = false

        override fun getOrCreateKey(): SecretKey {
            if (!misfireOnce) return real.getOrCreateKey()
            misfireOnce = false
            return SecretKeySpec(ByteArray(32) { 99 }, "AES")
        }
    }

    private companion object {
        const val FOUR_DIGIT_PIN = "1234"
    }
}
