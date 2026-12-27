package com.vaultkeeper.app.presentation.settings

import com.vaultkeeper.app.security.FakeBiometricHelper
import com.vaultkeeper.app.security.FakeKeyProvider
import com.vaultkeeper.app.security.InMemoryVaultKeyStore
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.PinResult
import com.vaultkeeper.app.security.VaultPassphraseProvider
import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The order the steps have to be taken in, over a real PinManager. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChangePinViewModelTest {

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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(): ChangePinViewModel {
        pinManager.setPin(OLD)
        return ChangePinViewModel(pinManager, FakeBiometricHelper())
    }

    @Test
    fun `the old PIN and then a new one changes it`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.submitCurrentPin(OLD)
        runCurrent()
        assertEquals(ChangePinStep.NewPin(), viewModel.step.value)

        viewModel.saveNewPin(NEW)
        assertEquals(ChangePinStep.NewPin(saving = true), viewModel.step.value)
        runCurrent()

        assertEquals(ChangePinStep.Changed, viewModel.step.value)
        session.lock()
        assertEquals(PinResult.Unlocked, pinManager.verifyPin(NEW))
    }

    @Test
    fun `an open vault is not enough to set a new PIN`() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertTrue(session.isUnlocked)

        viewModel.saveNewPin(NEW)
        runCurrent()

        assertEquals(ChangePinStep.CurrentPin, viewModel.step.value)
        assertTrue(pinManager.verifyPin(NEW) is PinResult.Wrong)
    }

    @Test
    fun `a wrong PIN stays on the first step and counts toward the lockout`() = runTest(dispatcher) {
        val viewModel = viewModel()

        repeat(PinManager.ATTEMPTS_PER_ROUND) {
            viewModel.submitCurrentPin("000000")
            runCurrent()
        }

        assertEquals(ChangePinStep.CurrentPin, viewModel.step.value)
        assertFalse(viewModel.gate.ui.value.keysEnabled)
        // The same lockout the lock screen has, so guessing here is no quicker.
        assertEquals(PinResult.LockedOut, pinManager.verifyPin(OLD))
    }

    @Test
    fun `a PIN that could not be saved says so and can be tried again`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.submitCurrentPin(OLD)
        runCurrent()

        store.full = true
        viewModel.saveNewPin(NEW)
        runCurrent()
        assertEquals(
            ChangePinStep.NewPin(failure = ChangePinViewModel.NOT_CHANGED_MESSAGE),
            viewModel.step.value,
        )

        store.full = false
        viewModel.saveNewPin(NEW)
        runCurrent()
        assertEquals(ChangePinStep.Changed, viewModel.step.value)
    }

    private companion object {
        const val OLD = "142857"
        const val NEW = "758241"
    }
}
