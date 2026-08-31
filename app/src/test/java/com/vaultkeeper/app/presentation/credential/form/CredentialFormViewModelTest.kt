package com.vaultkeeper.app.presentation.credential.form

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.FindDuplicateCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.UpdateCredentialUseCase
import com.vaultkeeper.app.security.PasswordGenerator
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

/**
 * The form's own rules, against a fake vault.
 *
 * Note what these tests never touch: `onSiteUrlChange` with a non-blank value. URL validation goes
 * through android.util.Patterns, which does not exist on a JVM, and this module does not enable
 * returnDefaultValues -- so exercising it here would need Robolectric to assert something the
 * platform already guarantees. Everything else in this ViewModel is plain Kotlin and belongs here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CredentialFormViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeCredentialRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = CredentialFormViewModel(
        repository = repository,
        addCredential = AddCredentialUseCase(repository),
        findDuplicates = FindDuplicateCredentialsUseCase(repository),
        updateCredential = UpdateCredentialUseCase(repository),
        getCredentialGroups = GetCredentialGroupsUseCase(repository),
        passwordGenerator = PasswordGenerator(),
    )

    private fun fill(
        viewModel: CredentialFormViewModel,
        siteName: String = "Deploy key",
        username: String = "svc@example.com",
        password: String = "hunter2",
        group: String = "",
    ) {
        viewModel.onSiteNameChange(siteName)
        viewModel.onUsernameChange(username)
        viewModel.onPasswordChange(password)
        viewModel.onGroupChange(group)
    }

    @Test
    fun `a new credential is saved with its group`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = "Production")
        viewModel.onSave()
        runCurrent()

        assertEquals("Production", repository.stored.value.single().group)
    }

    @Test
    fun `a group differing only in case joins the one already in the vault`() =
        runTest(dispatcher) {
            repository.stored.value = listOf(
                Credential(
                    id = 1,
                    siteName = "Existing",
                    username = "someone",
                    password = "pw",
                    group = "Production",
                ),
            )
            val viewModel = viewModel()
            // The groups collector has to have run, or availableGroups is still empty and there is
            // nothing to canonicalise against -- which is the bug this asserts against.
            runCurrent()

            fill(viewModel, group = "  production ")
            viewModel.onSave()
            runCurrent()

            val saved = repository.stored.value.single { it.siteName == "Deploy key" }
            assertEquals("Production", saved.group)
        }

    @Test
    fun `a blank group is stored as no group at all`() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = "   ")
        viewModel.onSave()
        runCurrent()

        assertNull(repository.stored.value.single().group)
    }

    @Test
    fun `loading an existing credential fills its group into the form`() = runTest(dispatcher) {
        repository.stored.value = listOf(
            Credential(
                id = 7,
                siteName = "Staging API",
                username = "svc",
                password = "pw",
                group = "Staging",
            ),
        )
        val viewModel = viewModel()

        viewModel.load(7L)
        runCurrent()

        assertEquals("Staging", viewModel.state.value.group)
        // load() copies onto the current state rather than replacing it, so the dropdown's list
        // survives the load instead of being blanked by it.
        assertEquals(listOf("Staging"), viewModel.state.value.availableGroups)
    }

    private fun storedDuplicate(
        id: Long = 9,
        password: String = "the stored password",
        group: String? = null,
    ) = Credential(
        id = id,
        siteName = "Deploy key",
        siteUrl = null,
        username = "svc@example.com",
        password = password,
        group = group,
        createdAtEpochMillis = 5_000L,
        updatedAtEpochMillis = 5_000L,
    )

    @Test
    fun `saving a look-alike raises the prompt instead of writing`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate())
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel)
        viewModel.onSave()
        runCurrent()

        val prompt = viewModel.state.value.duplicatePrompt
        assertEquals(9L, prompt?.primary?.existing?.id)
        // Nothing was written, and nothing was lost: the form still holds what was typed.
        assertEquals(1, repository.stored.value.size)
        assertEquals("hunter2", viewModel.state.value.password)
    }

    @Test
    fun `the prompt names the fields an update would rewrite`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate(group = "Production"))
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = "Production")
        viewModel.onSave()
        runCurrent()

        val prompt = viewModel.state.value.duplicatePrompt!!
        assertEquals(setOf(CredentialField.PASSWORD), prompt.changes)
        assertFalse(prompt.identical)
        assertTrue(prompt.canUpdate)
    }

    @Test
    fun `a candidate identical to the stored entry is reported as such`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate(password = "hunter2"))
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel)
        viewModel.onSave()
        runCurrent()

        assertTrue(viewModel.state.value.duplicatePrompt!!.identical)
    }

    @Test
    fun `Save anyway writes the second entry`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate())
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel)
        viewModel.onSave()
        runCurrent()
        viewModel.onSaveAnyway()
        runCurrent()

        // Two entries on purpose: same site, same username, different environment is legitimate.
        assertEquals(2, repository.stored.value.size)
        assertNull(viewModel.state.value.duplicatePrompt)
    }

    @Test
    fun `Update writes onto the existing row and adds nothing`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate())
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = "Production")
        viewModel.onSave()
        runCurrent()
        viewModel.onUpdateExisting()
        runCurrent()

        val stored = repository.stored.value.single()
        assertEquals("hunter2", stored.password)
        assertEquals("Production", stored.group)
        // The id and the creation date belong to the row that was already there, so this is an
        // update of that credential rather than a delete and re-add wearing its values.
        assertEquals(9L, stored.id)
        assertEquals(5_000L, stored.createdAtEpochMillis)
        assertTrue(stored.updatedAtEpochMillis > 5_000L)
    }

    @Test
    fun `dismissing the prompt writes nothing and keeps the form intact`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate())
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = "Staging")
        viewModel.onSave()
        runCurrent()
        viewModel.onDismissDuplicate()
        runCurrent()

        assertNull(viewModel.state.value.duplicatePrompt)
        assertEquals(1, repository.stored.value.size)
        assertEquals("Staging", viewModel.state.value.group)
        // loading has to come back down, or the Save button stays disabled forever.
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `editing a credential does not flag it as a duplicate of itself`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate())
        val viewModel = viewModel()

        viewModel.load(9L)
        runCurrent()
        viewModel.onPasswordChange("a new password")
        viewModel.onSave()
        runCurrent()

        assertNull(viewModel.state.value.duplicatePrompt)
        assertEquals("a new password", repository.stored.value.single().password)
    }

    @Test
    fun `editing into a collision warns but offers no update`() = runTest(dispatcher) {
        repository.stored.value = listOf(
            storedDuplicate(id = 9),
            Credential(
                id = 10,
                siteName = "Something else",
                username = "other@example.com",
                password = "pw",
                createdAtEpochMillis = 1_000L,
            ),
        )
        val viewModel = viewModel()

        viewModel.load(10L)
        runCurrent()
        // Edited until it collides with row 9.
        viewModel.onSiteNameChange("Deploy key")
        viewModel.onUsernameChange("svc@example.com")
        viewModel.onSave()
        runCurrent()

        val prompt = viewModel.state.value.duplicatePrompt!!
        assertEquals(9L, prompt.primary.existing.id)
        // LEARN: Update is withheld here because it could only mean writing this row's values over
        // row 9 -- leaving the edit unapplied -- or merging the two, which deletes a credential
        // with no undo. The warning is worth showing; the destructive shortcut is not.
        assertFalse(prompt.canUpdate)
    }
}
