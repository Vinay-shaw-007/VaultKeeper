package com.vaultkeeper.app.presentation.credential.form

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.FakeAutofillLinkRepository
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.usecase.AddCredentialUseCase
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.FindDuplicateCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.UpdateCredentialUseCase
import com.vaultkeeper.app.domain.password.PasswordRecipe
import com.vaultkeeper.app.domain.totp.TotpKey
import com.vaultkeeper.app.security.GeneratorSettings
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
    private val groupRepository = FakeGroupRepository()
    private val links = FakeAutofillLinkRepository()
    private val generatorSettings = object : GeneratorSettings {
        override var recipe = PasswordRecipe()
    }

    private val production = CredentialGroup(id = 1, name = "Production")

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
        findForAutofill = FindAutofillCredentialsUseCase(repository, links),
        links = links,
        updateCredential = UpdateCredentialUseCase(repository),
        getCredentialGroups = GetCredentialGroupsUseCase(groupRepository),
        passwordGenerator = PasswordGenerator(),
        generatorSettings = generatorSettings,
    )

    private fun fill(
        viewModel: CredentialFormViewModel,
        siteName: String = "Deploy key",
        username: String = "svc@example.com",
        password: String = "hunter2",
        group: CredentialGroup? = null,
    ) {
        viewModel.onSiteNameChange(siteName)
        viewModel.onUsernameChange(username)
        viewModel.onPasswordChange(password)
        viewModel.onGroupChange(group)
    }

    @Test
    fun `a new credential is saved into the group that was picked`() = runTest(dispatcher) {
        groupRepository.stored.value = listOf(production)
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = production)
        viewModel.onSave()
        runCurrent()

        assertEquals(production, repository.stored.value.single().group)
    }

    @Test
    fun `picking no group stores no group`() = runTest(dispatcher) {
        groupRepository.stored.value = listOf(production)
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = null)
        viewModel.onSave()
        runCurrent()

        assertNull(repository.stored.value.single().group)
    }

    @Test
    fun `the form offers the groups that exist and nothing else`() = runTest(dispatcher) {
        // Including an empty one: the picker lists what the user made, not what other credentials
        // happen to mention. Under the old design an empty group could not have appeared here.
        groupRepository.stored.value = listOf(production, CredentialGroup(id = 2, name = "Archive"))
        val viewModel = viewModel()
        runCurrent()

        assertEquals(
            listOf("Archive", "Production"),
            viewModel.state.value.availableGroups.map { it.name },
        )
    }

    @Test
    fun `a group deleted while the form is open is dropped from the selection`() =
        runTest(dispatcher) {
            groupRepository.stored.value = listOf(production)
            val viewModel = viewModel()
            runCurrent()
            fill(viewModel, group = production)

            // Groups are managed on another screen, so this really can happen underneath the form.
            // Saving against a deleted group would fail on the foreign key; falling back to
            // ungrouped is visible in the picker and costs nothing else that was typed.
            groupRepository.delete(production.id)
            runCurrent()

            assertNull(viewModel.state.value.group)
            assertEquals("hunter2", viewModel.state.value.password)
        }

    @Test
    fun `loading an existing credential fills its group into the form`() = runTest(dispatcher) {
        val staging = CredentialGroup(id = 5, name = "Staging")
        groupRepository.stored.value = listOf(staging)
        repository.stored.value = listOf(
            Credential(
                id = 7,
                siteName = "Staging API",
                username = "svc",
                password = "pw",
                group = staging,
            ),
        )
        val viewModel = viewModel()

        viewModel.load(7L)
        runCurrent()

        assertEquals(staging, viewModel.state.value.group)
        // load() copies onto the current state rather than replacing it, so the picker's list
        // survives the load instead of being blanked by it.
        assertEquals(listOf("Staging"), viewModel.state.value.availableGroups.map { it.name })
    }


    private fun storedDuplicate(
        id: Long = 9,
        password: String = "the stored password",
        group: CredentialGroup? = null,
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
    fun `a save opens only the password of the entry it warns about`() = runTest(dispatcher) {
        // One email address on every entry is how most people live, so "every credential with this
        // username" is the whole vault. Decrypting all of it took six seconds per 40 entries.
        repository.stored.value = List(40) { index ->
            storedDuplicate(id = 100L + index).copy(siteName = "Unrelated $index")
        } + storedDuplicate(id = 9)
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel)
        viewModel.onSave()
        runCurrent()

        assertEquals(9L, viewModel.state.value.duplicatePrompt?.primary?.existing?.id)
        assertEquals(listOf(9L), repository.opened)
    }

    @Test
    fun `the prompt names the fields an update would rewrite`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate(group = production))
        val viewModel = viewModel()
        runCurrent()

        fill(viewModel, group = production)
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

        fill(viewModel, group = production)
        viewModel.onSave()
        runCurrent()
        viewModel.onUpdateExisting()
        runCurrent()

        val stored = repository.stored.value.single()
        assertEquals("hunter2", stored.password)
        assertEquals(production, stored.group)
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

        fill(viewModel, group = CredentialGroup(id = 5, name = "Staging"))
        viewModel.onSave()
        runCurrent()
        viewModel.onDismissDuplicate()
        runCurrent()

        assertNull(viewModel.state.value.duplicatePrompt)
        assertEquals(1, repository.stored.value.size)
        assertEquals("Staging", viewModel.state.value.group?.name)
        // loading has to come back down, or the Save button stays disabled forever.
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `an edit form is not ready until the stored values are in it`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate())
        val viewModel = viewModel()

        viewModel.load(9L)
        assertFalse(viewModel.state.value.stored)
        runCurrent()

        assertTrue(viewModel.state.value.stored)
        assertEquals(storedDuplicate().password, viewModel.state.value.password)
    }

    @Test
    fun `an entry with an unreadable password opens with everything else in place`() =
        runTest(dispatcher) {
            repository.stored.value = listOf(storedDuplicate())
            repository.unreadable += 9
            val viewModel = viewModel()

            viewModel.load(9L)
            runCurrent()

            val state = viewModel.state.value
            assertTrue(state.passwordUnreadable)
            assertEquals("Deploy key", state.siteName)
            assertEquals("svc@example.com", state.username)
            // Nothing to save until there is a password, or the entry would be stored without one.
            assertEquals("", state.password)
            assertFalse(state.canSave)

            viewModel.onPasswordChange("a new password")
            viewModel.onSave()
            runCurrent()
            assertEquals("a new password", repository.stored.value.single().password)
        }

    @Test
    fun `a look-alike with an unreadable password still warns, and can be updated`() =
        runTest(dispatcher) {
            repository.stored.value = listOf(storedDuplicate())
            repository.unreadable += 9
            val viewModel = viewModel()
            runCurrent()

            fill(viewModel)
            viewModel.onSave()
            runCurrent()

            val prompt = viewModel.state.value.duplicatePrompt!!
            assertEquals(setOf(CredentialField.PASSWORD), prompt.changes)
            viewModel.onUpdateExisting()
            runCurrent()
            assertEquals("hunter2", repository.stored.value.single().password)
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

    // ---- Notes, one-time codes and the generator --------------------------------------------

    private val key = TotpKey("JBSWY3DPEHPK3PXP")

    @Test
    fun `notes and a pasted key are saved, and something that is no key is not`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fill(viewModel)
        viewModel.onNotesChange(" codes \n")
        viewModel.onTotpChange("not a key!")
        assertTrue(viewModel.state.value.totpError)
        assertFalse(viewModel.state.value.canSave)

        viewModel.onTotpChange("jbsw y3dp ehpk 3pxp")
        viewModel.onSave()
        runCurrent()

        assertEquals("codes", repository.stored.value.single().notes)
        assertEquals(key, repository.stored.value.single().totp)
    }

    @Test
    fun `an edit shows notes and key, and clearing them takes them out`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate().copy(notes = "codes", totp = key))
        val viewModel = viewModel()
        viewModel.load(9L)
        runCurrent()
        assertEquals("codes", viewModel.state.value.notes)
        assertEquals(key, viewModel.state.value.totpKey)

        viewModel.onNotesChange("")
        viewModel.onTotpChange("")
        viewModel.onSave()
        runCurrent()

        assertEquals("", repository.stored.value.single().notes)
        assertNull(repository.stored.value.single().totp)
    }

    @Test
    fun `notes that cannot be read survive an edit, unless new ones are typed`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate().copy(notes = "sealed", totp = key))
        repository.unreadableExtras[9] = setOf(CredentialField.NOTES, CredentialField.ONE_TIME_CODE)
        val viewModel = viewModel()
        viewModel.load(9L)
        runCurrent()
        assertEquals("", viewModel.state.value.notes)

        viewModel.onPasswordChange("new")
        viewModel.onTotpChange("GEZDGNBVGY3TQOJQ")
        viewModel.onSave()
        runCurrent()

        val stored = repository.stored.value.single()
        assertEquals("new", stored.password)
        assertEquals("sealed", stored.notes)
        assertEquals(TotpKey("GEZDGNBVGY3TQOJQ"), stored.totp)
    }

    @Test
    fun `updating a look-alike keeps the notes and key the new one lacks`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate().copy(notes = "codes", totp = key))
        val viewModel = viewModel()
        fill(viewModel)
        viewModel.onSave()
        runCurrent()

        // Nor does the dialog say that they would change.
        assertEquals(setOf(CredentialField.PASSWORD), viewModel.state.value.duplicatePrompt?.changes)
        viewModel.onUpdateExisting()
        runCurrent()

        val stored = repository.stored.value.single()
        assertEquals("hunter2", stored.password)
        assertEquals("codes", stored.notes)
        assertEquals(key, stored.totp)
    }

    @Test
    fun `updating a look-alike says when notes would be replaced`() = runTest(dispatcher) {
        repository.stored.value = listOf(storedDuplicate(password = "hunter2").copy(notes = "codes"))
        val viewModel = viewModel()
        fill(viewModel)
        viewModel.onNotesChange("other")
        viewModel.onSave()
        runCurrent()

        assertEquals(setOf(CredentialField.NOTES), viewModel.state.value.duplicatePrompt?.changes)
    }

    @Test
    fun `a login from another app leaves the notes and key of the entry it updates`() = runTest(dispatcher) {
        repository.stored.value = listOf(
            storedDuplicate().copy(siteName = "Bank App", username = "alice", notes = "codes", totp = key),
        )
        val viewModel = viewModel()
        viewModel.prefill(appDraft())
        runCurrent()
        viewModel.onSave()
        runCurrent()
        viewModel.onUpdateExisting()
        runCurrent()

        val stored = repository.stored.value.single()
        assertEquals("typed", stored.password)
        assertEquals("codes", stored.notes)
        assertEquals(key, stored.totp)
    }

    @Test
    fun `the generator remembers the settings that were used`() {
        val recipe = PasswordRecipe(length = 20, avoidLookAlikes = true)
        val viewModel = viewModel()

        assertEquals(20, viewModel.generatePassword(recipe).length)
        assertEquals(PasswordRecipe(), viewModel.generatorRecipe)
        viewModel.onRecipeUsed(recipe)
        assertEquals(recipe, viewModel().generatorRecipe)
    }

    // ---- A login that was just typed into another app ----------------------------------------

    private fun appDraft(username: String = "alice", password: String = "typed"): CredentialDraft {
        val target = AutofillTarget.identify("com.bank.app", claimedDomain = null, browsers = { false }) {
            listOf("bank-key")
        }
        return CredentialDraft(
            siteName = "Bank App",
            siteUrl = "",
            username = username,
            password = password,
            target = target,
            link = AutofillLink.to(target, "Bank App"),
        )
    }

    private val bank = Credential(
        id = 5,
        siteName = "My bank",
        username = "alice",
        password = "old",
        group = production,
        createdAtEpochMillis = 1_000L,
    )

    @Test
    fun `a new login waits to be checked and is then remembered for its app`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.prefill(appDraft())
        runCurrent()
        assertNull(viewModel.state.value.duplicatePrompt)
        assertFalse(viewModel.state.value.loading)
        assertTrue("nothing may be stored before Save is tapped", repository.stored.value.isEmpty())

        viewModel.onSave()
        runCurrent()

        val saved = repository.stored.value.single()
        assertEquals(listOf("Bank App", "alice", "typed"), listOf(saved.siteName, saved.username, saved.password))
        assertEquals("com.bank.app", saved.links.single().packageName)
    }

    @Test
    fun `a changed password updates the login suggested there and nothing else about it`() =
        runTest(dispatcher) {
            repository.stored.value = listOf(bank)
            links.add(bank.id, appDraft().link!!)
            val viewModel = viewModel()

            viewModel.prefill(appDraft())
            runCurrent()

            // Found although the names have nothing in common, and without Save being tapped.
            val prompt = viewModel.state.value.duplicatePrompt!!
            assertTrue(prompt.primary.matchedOnPlace)
            assertEquals(setOf(CredentialField.PASSWORD), prompt.changes)

            viewModel.onUpdateExisting()
            runCurrent()

            val updated = repository.stored.value.single()
            assertEquals("typed", updated.password)
            assertEquals(bank.siteName, updated.siteName)
            assertEquals(production, updated.group)
            assertEquals(bank.createdAtEpochMillis, updated.createdAtEpochMillis)
        }

    @Test
    fun `a page with no username on it takes the username of the one login used there`() =
        runTest(dispatcher) {
            repository.stored.value = listOf(bank)
            links.add(bank.id, appDraft().link!!)
            val viewModel = viewModel()

            viewModel.prefill(appDraft(username = ""))
            runCurrent()

            assertEquals("alice", viewModel.state.value.username)
            assertEquals(5L, viewModel.state.value.duplicatePrompt!!.primary.existing.id)
        }

    @Test
    fun `with two logins used there it does not guess the username`() = runTest(dispatcher) {
        repository.stored.value = listOf(bank, bank.copy(id = 6, username = "bob"))
        links.add(5, appDraft().link!!)
        links.add(6, appDraft().link!!)
        val viewModel = viewModel()

        viewModel.prefill(appDraft(username = ""))
        runCurrent()

        assertEquals("", viewModel.state.value.username)
        assertNull(viewModel.state.value.duplicatePrompt)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun `a login that is stored exactly like this says so`() = runTest(dispatcher) {
        repository.stored.value = listOf(bank)
        links.add(bank.id, appDraft().link!!)
        val viewModel = viewModel()

        viewModel.prefill(appDraft(password = "old"))
        runCurrent()

        assertTrue(viewModel.state.value.duplicatePrompt!!.identical)
    }

    @Test
    fun `updating an entry it only resembled remembers the app from then on`() = runTest(dispatcher) {
        repository.stored.value = listOf(bank.copy(siteName = "Bank App"))
        val viewModel = viewModel()

        viewModel.prefill(appDraft())
        runCurrent()
        viewModel.onUpdateExisting()
        runCurrent()

        assertEquals(setOf(5L), links.linkedTo(appDraft().target))
    }
}
