package com.vaultkeeper.app.presentation.lock

import androidx.fragment.app.FragmentActivity
import com.vaultkeeper.app.security.BiometricHelper
import com.vaultkeeper.app.security.BiometricResult
import com.vaultkeeper.app.security.KeyProvider
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.PinStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

/**
 * Proves the failed-attempt lockout on the JVM, in virtual time -- the 30-second wait costs the
 * test suite nothing, and the assertions are exact rather than timing-dependent.
 *
 * This test is only possible because BiometricHelper and PinStore are interfaces: the real ones
 * need BiometricManager and SharedPreferences, neither of which exists off a device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LockViewModelTest {

    private class FakeKeyProvider : KeyProvider {
        private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        override fun getOrCreateKey() = key
        override fun hasKey() = true
        override fun deleteKey() = Unit
    }

    private class InMemoryPinStore : PinStore {
        private var record: String? = null
        private var attempts = 0
        override fun readRecord(): String? = record
        override fun writeRecord(record: String) { this.record = record }
        override fun clearRecord() { record = null }
        override fun readFailedAttempts(): Int = attempts
        override fun writeFailedAttempts(count: Int) { attempts = count }
    }

    /** Never actually invoked here -- the lockout is a PIN-path concern. */
    private class FakeBiometricHelper : BiometricHelper {
        override fun availability(): BiometricResult = BiometricResult.NotEnrolled
        override suspend fun authenticate(activity: FragmentActivity): BiometricResult =
            BiometricResult.NotAvailable
    }

    // Shared by Dispatchers.setMain (so viewModelScope is virtual) and by PinManager (so the PBKDF2
    // work is on the same scheduler). Without that second half, hashing would run on a real thread
    // pool the test scheduler cannot wait for, and the assertions would race it.
    private val dispatcher = StandardTestDispatcher()
    private val store = InMemoryPinStore()
    private val pinManager = PinManager(store, KeystoreManager(FakeKeyProvider()), dispatcher)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = LockViewModel(pinManager, FakeBiometricHelper())

    @Test
    fun `five wrong PINs lock the screen out for thirty seconds, then input re-enables`() =
        runTest(dispatcher) {
            pinManager.setPin(CORRECT_PIN)
            val viewModel = viewModel()

            repeat(LockViewModel.MAX_ATTEMPTS) {
                viewModel.submitPin(WRONG_PIN)
                runCurrent()
            }

            val lockedOut = viewModel.authState.value
            assertTrue("expected LockedOut, was $lockedOut", lockedOut is AuthState.LockedOut)
            assertEquals(
                LockViewModel.LOCKOUT_SECONDS,
                (lockedOut as AuthState.LockedOut).remainingSeconds,
            )

            // The countdown is live, not a single static value.
            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(
                LockViewModel.LOCKOUT_SECONDS - 3,
                (viewModel.authState.value as AuthState.LockedOut).remainingSeconds,
            )

            // Even the correct PIN is refused while the lockout is being served.
            viewModel.submitPin(CORRECT_PIN)
            runCurrent()
            assertTrue(viewModel.authState.value is AuthState.LockedOut)

            advanceTimeBy(LockViewModel.LOCKOUT_SECONDS * 1_000L)
            runCurrent()

            assertEquals(AuthState.Idle, viewModel.authState.value)
            assertEquals(0, pinManager.failedAttempts)
        }

    @Test
    fun `the correct PIN authenticates and emits one navigation event`() = runTest(dispatcher) {
        pinManager.setPin(CORRECT_PIN)
        val viewModel = viewModel()

        var navigations = 0
        backgroundScope.launch { viewModel.navigationEvent.collect { navigations++ } }
        runCurrent()

        viewModel.submitPin(CORRECT_PIN)
        runCurrent()

        assertEquals(AuthState.Authenticated, viewModel.authState.value)
        assertEquals(1, navigations)
    }

    @Test
    fun `a wrong PIN reports how many attempts have been used`() = runTest(dispatcher) {
        pinManager.setPin(CORRECT_PIN)
        val viewModel = viewModel()

        viewModel.submitPin(WRONG_PIN)
        runCurrent()

        assertEquals(AuthState.Failed(attempts = 1), viewModel.authState.value)
    }

    @Test
    fun `a lockout survives the app being killed and restarted`() = runTest(dispatcher) {
        pinManager.setPin(CORRECT_PIN)
        val viewModel = viewModel()
        repeat(LockViewModel.MAX_ATTEMPTS) {
            viewModel.submitPin(WRONG_PIN)
            runCurrent()
        }

        // A fresh ViewModel over the same store is what a cold launch looks like. The counter is on
        // disk, so force-stopping the app cannot be used to skip the wait or reset the strikes.
        val afterRestart = viewModel()
        runCurrent()

        assertTrue(afterRestart.authState.value is AuthState.LockedOut)
    }

    private companion object {
        const val CORRECT_PIN = "1234"
        const val WRONG_PIN = "0000"
    }
}
