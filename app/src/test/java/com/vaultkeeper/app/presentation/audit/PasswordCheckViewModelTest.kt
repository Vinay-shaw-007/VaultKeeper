package com.vaultkeeper.app.presentation.audit

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.password.PasswordAudit
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.security.VaultSession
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM unit test: the check follows the vault, and nothing it found outlives a lock. */
@OptIn(ExperimentalCoroutinesApi::class)
class PasswordCheckViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeCredentialRepository()
    private val session = VaultSession().apply { unlock(ByteArray(32)) }

    private fun viewModel() =
        PasswordCheckViewModel(repository, PasswordAudit(repository, { _, _ -> false }, dispatcher), session)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.stored.value = listOf(login(1, "a"), login(2, "a"), login(3, "b"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun login(id: Long, password: String) =
        Credential(id = id, siteName = "Site $id", username = "alice", password = password)

    @Test
    fun `fixing an entry takes it off the list without being asked`() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertNull(viewModel.state.value.report)
        backgroundScope.launch { viewModel.state.collect { } }
        runCurrent()
        assertEquals(1, viewModel.state.value.report?.reused?.size)
        assertNull(viewModel.state.value.progress)

        repository.opened.clear()
        repository.update(login(2, "new").copy(updatedAtEpochMillis = 5))
        runCurrent()

        assertTrue(viewModel.state.value.report!!.clean)
        assertEquals(listOf(2L), repository.opened)
    }

    @Test
    fun `a lock drops the report, and the next unlock starts over`() = runTest(dispatcher) {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.state.collect { } }
        runCurrent()

        session.lock()
        runCurrent()
        assertNull(viewModel.state.value.report)

        repository.opened.clear()
        session.unlock(ByteArray(32))
        runCurrent()
        assertEquals(1, viewModel.state.value.report?.reused?.size)
        assertEquals(listOf(1L, 2L, 3L), repository.opened)
    }

    @Test
    fun `a lock while another screen is in front forgets too`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val screen = launch { viewModel.state.collect { } }
        runCurrent()
        screen.cancel()
        advanceTimeBy(10_000)

        session.lock()
        runCurrent()
        session.unlock(ByteArray(32))
        repository.opened.clear()
        backgroundScope.launch { viewModel.state.collect { } }
        runCurrent()

        assertEquals(listOf(1L, 2L, 3L), repository.opened)
    }
}
