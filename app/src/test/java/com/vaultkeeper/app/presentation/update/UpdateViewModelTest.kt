package com.vaultkeeper.app.presentation.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import com.vaultkeeper.app.domain.update.AppUpdate
import com.vaultkeeper.app.domain.update.UpdateLog
import com.vaultkeeper.app.update.AppUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

/** JVM unit test: when the list has something to say about an update, and that it says it once. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val updates = FakeAppUpdates()
    private val log = object : UpdateLog {
        override var lastAskedAt: Long? = null
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(): UpdateViewModel {
        val viewModel = UpdateViewModel(updates, log)
        backgroundScope.launch { viewModel.state.collect { } }
        runCurrent()
        return viewModel
    }

    @Test
    fun `says nothing when there is nothing newer`() = runTest(dispatcher) {
        assertEquals(UpdateUiState(), watched().state.value)
    }

    @Test
    fun `asks once, and not again for a week`() = runTest(dispatcher) {
        updates.state.value = AppUpdate.AVAILABLE
        val viewModel = watched()
        assertTrue(viewModel.state.value.ask)

        viewModel.onAsk(NoLauncher)
        // As when the list is left and come back to before anything else has changed.
        viewModel.onAsk(NoLauncher)
        assertEquals(1, updates.asked)

        // The next start of the app.
        assertFalse(watched().state.value.ask)
    }

    @Test
    fun `a question that was never shown does not cost a week`() = runTest(dispatcher) {
        updates.state.value = AppUpdate.AVAILABLE
        updates.canAsk = false

        watched().onAsk(NoLauncher)

        assertNull(log.lastAskedAt)
    }

    @Test
    fun `an update that is ready is offered however recently somebody was asked`() = runTest(dispatcher) {
        log.lastAskedAt = System.currentTimeMillis()
        updates.state.value = AppUpdate.READY
        val viewModel = watched()
        assertTrue(viewModel.state.value.ready)

        viewModel.onPostpone()
        runCurrent()
        assertFalse(viewModel.state.value.ready)

        assertTrue(watched().state.value.ready)
    }

    @Test
    fun `an install that fails says so and can be tried again`() = runTest(dispatcher) {
        updates.state.value = AppUpdate.READY
        updates.installs = false
        val viewModel = watched()

        viewModel.onInstall()
        // The Play Store takes the download back at this point.
        updates.state.value = AppUpdate.NONE
        runCurrent()
        assertEquals(UpdateUiState(ready = true, failed = true), viewModel.state.value)

        updates.installs = true
        viewModel.onInstall()
        runCurrent()
        assertFalse(viewModel.state.value.failed)
        assertEquals(2, updates.installsTried)
    }

    private class FakeAppUpdates : AppUpdates {
        override val state = MutableStateFlow(AppUpdate.NONE)
        var canAsk = true
        var installs = true
        var asked = 0
        var installsTried = 0

        override fun ask(launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean {
            if (canAsk) asked++
            return canAsk
        }

        override suspend fun install(): Boolean {
            installsTried++
            return installs
        }
    }

    private object NoLauncher : ActivityResultLauncher<IntentSenderRequest>() {
        override val contract: ActivityResultContract<IntentSenderRequest, *>
            get() = ActivityResultContracts.StartIntentSenderForResult()

        override fun launch(input: IntentSenderRequest, options: ActivityOptionsCompat?) = Unit
        override fun unregister() = Unit
    }
}
