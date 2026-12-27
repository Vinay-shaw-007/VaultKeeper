package com.vaultkeeper.app.presentation.autofill

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.PickedLogin
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.FakeAutofillLinkRepository
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.RevealPasswordUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

/** JVM unit test: what somebody signing in to another app is offered, and what leaves the vault. */
@OptIn(ExperimentalCoroutinesApi::class)
class AutofillPickerViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeCredentialRepository().apply {
        stored.value = listOf(
            Credential(id = 1, siteName = "GitHub", siteUrl = "https://github.com", username = "alice", password = "hunter2"),
            Credential(id = 2, siteName = "Bank", username = "alice", password = "swordfish"),
            Credential(
                id = 3,
                siteName = "Wiki",
                username = "bob",
                password = "letmein",
                group = CredentialGroup(id = 1, name = "Work"),
            ),
        )
    }

    private val links = FakeAutofillLinkRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(
        packageName: String = "com.github.android",
        browser: Boolean = false,
    ) = AutofillPickerViewModel(
        FindAutofillCredentialsUseCase(repository, links),
        RevealPasswordUseCase(repository),
        links,
    ).apply {
        load(
            AutofillTarget.identify(packageName, claimedDomain = null, browsers = { browser }) { listOf("signer") },
            appName = "Some app",
        )
    }

    private val AutofillPickerViewModel.ids get() = state.value.visible.map { it.id }

    @Test
    fun `only the matches are listed until the user asks for the rest`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        assertEquals(listOf(1L), viewModel.ids)
        assertFalse(viewModel.state.value.showingAll)

        viewModel.onShowAll()
        assertEquals(setOf(1L, 2L, 3L), viewModel.ids.toSet())
    }

    @Test
    fun `an app that matches nothing gets the whole list, and is known to have matched nothing`() =
        runTest(dispatcher) {
            val viewModel = viewModel("com.unknown.app")
            runCurrent()

            assertEquals(setOf(1L, 2L, 3L), viewModel.ids.toSet())
            // What the screen's "none of your logins match" line hangs on.
            assertTrue(viewModel.state.value.matched.isEmpty())
        }

    @Test
    fun `searching looks through everything and not just the matches`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        viewModel.onQueryChange("ban")
        assertEquals(listOf(2L), viewModel.ids)
        viewModel.onQueryChange("work")
        assertEquals(listOf(3L), viewModel.ids)
        viewModel.onQueryChange(" ")
        assertEquals(listOf(1L), viewModel.ids)
    }

    @Test
    fun `picking opens one password and hands over one login`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()
        assertTrue(repository.opened.isEmpty())

        viewModel.onPick(viewModel.state.value.visible.single())
        // A second tap while the first is being decrypted.
        viewModel.onPick(viewModel.state.value.visible.single())
        runCurrent()

        assertEquals(PickedLogin("alice", "hunter2"), viewModel.picked.first())
        assertEquals(listOf(1L), repository.opened)
    }

    @Test
    fun `a login picked from the full list is a match the next time`() = runTest(dispatcher) {
        val first = viewModel("com.unknown.app")
        runCurrent()
        assertTrue(first.state.value.canRemember)
        first.onPick(first.state.value.all.single { it.id == 2L })
        runCurrent()

        val second = viewModel("com.unknown.app")
        runCurrent()

        assertEquals(listOf(2L), second.ids)
        assertEquals("Some app", links.stored.value.single().second.label)
    }

    @Test
    fun `nothing is remembered when the box is unticked`() = runTest(dispatcher) {
        val viewModel = viewModel("com.unknown.app")
        runCurrent()

        viewModel.onRememberChange(false)
        viewModel.onPick(viewModel.state.value.all.first())
        runCurrent()

        assertTrue(links.stored.value.isEmpty())
    }

    @Test
    fun `nothing is remembered for a login that matched already`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        viewModel.onPick(viewModel.state.value.visible.single())
        runCurrent()

        assertTrue(links.stored.value.isEmpty())
    }

    @Test
    fun `a login saved while the app was hidden is tied to it the first time it is picked`() =
        runTest(dispatcher) {
            links.add(2, AutofillLink("com.unknown.app", certificate = "", webHost = "", label = "com.unknown.app"))
            val viewModel = viewModel("com.unknown.app")
            runCurrent()
            assertEquals(listOf(2L), viewModel.ids)

            viewModel.onPick(viewModel.state.value.visible.single())
            runCurrent()

            assertEquals(
                setOf(2L to AutofillLink("com.unknown.app", "signer", webHost = "", label = "Some app")),
                links.stored.value,
            )
        }

    @Test
    fun `a browser with no site on the screen is not offered to be remembered`() = runTest(dispatcher) {
        val viewModel = viewModel("com.unknown.app", browser = true)
        runCurrent()

        assertFalse(viewModel.state.value.canRemember)
        viewModel.onPick(viewModel.state.value.all.first())
        runCurrent()
        assertTrue(links.stored.value.isEmpty())
    }

    @Test
    fun `a login that cannot be read is named and the list stays open`() = runTest(dispatcher) {
        repository.unreadable += 1
        val viewModel = viewModel()
        runCurrent()
        val picked = mutableListOf<PickedLogin>()
        backgroundScope.launch { viewModel.picked.collect { picked += it } }

        viewModel.onPick(viewModel.state.value.visible.single())
        runCurrent()

        assertTrue(picked.isEmpty())
        assertTrue(links.stored.value.isEmpty())
        assertEquals("GitHub (alice)", viewModel.state.value.unreadable)
        assertFalse(viewModel.state.value.opening)
    }
}
