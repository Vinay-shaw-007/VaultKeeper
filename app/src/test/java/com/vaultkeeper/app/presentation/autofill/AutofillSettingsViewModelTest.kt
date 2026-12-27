package com.vaultkeeper.app.presentation.autofill

import android.content.Intent
import com.vaultkeeper.app.autofill.AutofillSettings
import com.vaultkeeper.app.autofill.ChromeAutofill
import com.vaultkeeper.app.autofill.ChromeAutofillState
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM unit test: what the autofill screen says, and what its one switch does. */
@OptIn(ExperimentalCoroutinesApi::class)
class AutofillSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = object : AutofillSettings {
        override var offerToSave = true
    }
    private val chrome = object : ChromeAutofill {
        var answer = ChromeAutofillState.OFF
        override suspend fun state() = answer
        override val settingsIntent: Intent get() = error("Not opened in a test")
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `Chrome is asked again each time the screen comes back`() = runTest(dispatcher) {
        val viewModel = AutofillSettingsViewModel(settings, chrome)
        assertNull(viewModel.chrome.value)

        viewModel.refresh()
        runCurrent()
        assertEquals(ChromeAutofillState.OFF, viewModel.chrome.value)

        chrome.answer = ChromeAutofillState.ON
        viewModel.refresh()
        runCurrent()
        assertEquals(ChromeAutofillState.ON, viewModel.chrome.value)
    }

    @Test
    fun `the switch is stored and shown`() {
        val viewModel = AutofillSettingsViewModel(settings, chrome)
        assertTrue(viewModel.offerToSave.value)

        viewModel.onOfferToSaveChange(false)

        assertFalse(viewModel.offerToSave.value)
        assertFalse(settings.offerToSave)
    }
}
