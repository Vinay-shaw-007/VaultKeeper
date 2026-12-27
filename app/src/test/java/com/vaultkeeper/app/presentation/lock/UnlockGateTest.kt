package com.vaultkeeper.app.presentation.lock

import com.vaultkeeper.app.security.FakeBiometricHelper
import com.vaultkeeper.app.security.FakeKeyProvider
import com.vaultkeeper.app.security.InMemoryVaultKeyStore
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.VaultPassphraseProvider
import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a PIN prompt shows, on the JVM, in virtual time -- a 30-second wait costs the suite nothing,
 * and the assertions are exact rather than timing-dependent. How long the waits are and when they
 * apply is PinManagerTest's subject.
 *
 * This test is only possible because BiometricHelper and VaultKeyStore are interfaces: the real
 * ones need BiometricManager and SharedPreferences, neither of which exists off a device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UnlockGateTest {

    // One scheduler for the gate, for PinManager's key derivation and for its clock. Without that,
    // the derivation would run on a real thread the test cannot wait for.
    private val dispatcher = StandardTestDispatcher()
    private val session = VaultSession()
    private val store = InMemoryVaultKeyStore()
    private val pinManager = PinManager(
        VaultPassphraseProvider(
            store = store,
            fileEraser = { },
            keystoreManager = KeystoreManager(FakeKeyProvider()),
            keyProvider = FakeKeyProvider(),
            dispatcher = dispatcher,
        ),
        store,
        session,
        elapsedMillis = { dispatcher.scheduler.currentTime },
    )

    private fun TestScope.gate() = UnlockGate(pinManager, FakeBiometricHelper(), backgroundScope)

    private suspend fun lockedVault() {
        pinManager.setPin(CORRECT_PIN)
        session.lock()
    }

    @Test
    fun `it says it is checking until the answer is known`() = runTest(dispatcher) {
        lockedVault()
        val gate = gate()

        gate.submitPin(WRONG_PIN)

        // Before the coroutine has run at all, so there is no frame in which a tap on Confirm
        // empties the dots and says nothing.
        assertTrue(gate.ui.value.checking)
        assertFalse(gate.ui.value.keysEnabled)
        runCurrent()
        assertFalse(gate.ui.value.checking)
        assertTrue(gate.ui.value.keysEnabled)
    }

    @Test
    fun `the correct PIN opens the vault and carries on once`() = runTest(dispatcher) {
        lockedVault()
        val gate = gate()
        var unlocked = 0

        gate.submitPin(CORRECT_PIN) { unlocked++ }
        runCurrent()

        assertTrue(session.isUnlocked)
        assertEquals(1, unlocked)
        // Not "authenticated": this gate may still be here the next time the vault locks.
        assertEquals(GateState.Idle, gate.ui.value.state)
    }

    @Test
    fun `a wrong PIN says how many are left and does not carry on`() = runTest(dispatcher) {
        lockedVault()
        val gate = gate()
        var unlocked = 0

        gate.submitPin(WRONG_PIN) { unlocked++ }
        runCurrent()

        assertEquals(GateState.WrongPin(attemptsLeft = 4), gate.ui.value.state)
        assertEquals("Incorrect PIN. 4 attempts left.", gate.ui.value.status?.text)
        assertEquals(0, unlocked)
    }

    @Test
    fun `five wrong PINs count down thirty seconds, then the keys come back`() =
        runTest(dispatcher) {
            lockedVault()
            val gate = gate()

            repeat(5) {
                gate.submitPin(WRONG_PIN)
                runCurrent()
            }

            assertEquals(GateState.LockedOut(remainingSeconds = 30), gate.ui.value.state)
            assertFalse(gate.ui.value.keysEnabled)

            // The countdown is live, not a single static value.
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(GateState.LockedOut(remainingSeconds = 27), gate.ui.value.state)

            // Even the correct PIN is refused while the wait is being served.
            gate.submitPin(CORRECT_PIN)
            runCurrent()
            assertFalse(session.isUnlocked)

            advanceTimeBy(27_000)
            runCurrent()
            assertEquals(GateState.WaitOver, gate.ui.value.state)
            assertTrue(gate.ui.value.keysEnabled)

            gate.submitPin(CORRECT_PIN)
            runCurrent()
            assertTrue(session.isUnlocked)
        }

    @Test
    fun `a wait survives the app being killed and restarted`() = runTest(dispatcher) {
        lockedVault()
        val gate = gate()
        repeat(5) {
            gate.submitPin(WRONG_PIN)
            runCurrent()
        }
        advanceTimeBy(10_000)

        // A new gate over the same store is what a cold launch looks like. It picks up where the
        // wait had got to: neither skipped nor started again.
        val afterRestart = gate()
        runCurrent()

        assertEquals(GateState.LockedOut(remainingSeconds = 20), afterRestart.ui.value.state)
    }

    private companion object {
        const val CORRECT_PIN = "142857"
        const val WRONG_PIN = "000000"
    }
}
