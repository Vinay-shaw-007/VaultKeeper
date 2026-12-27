package com.vaultkeeper.app.presentation.group

import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.usecase.CreateGroupUseCase
import com.vaultkeeper.app.domain.usecase.DeleteGroupUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.RenameGroupUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The screen that makes groups first-class, tested against a fake vault.
 *
 * The rules under test are the ones a user notices: a group cannot be created twice under two
 * spellings of the same name, renaming a group to a different case of itself is a correction rather
 * than a clash, and a rejected name leaves the dialog open with what was typed still in it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupListViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeGroupRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = GroupListViewModel(
        getCredentialGroups = GetCredentialGroupsUseCase(repository),
        createGroup = CreateGroupUseCase(repository),
        renameGroup = RenameGroupUseCase(repository),
        deleteGroup = DeleteGroupUseCase(repository),
    )

    @Test
    fun `there being no groups is only claimed once they have been read`() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertFalse(viewModel.loaded.value)

        backgroundScope.launch { viewModel.groups.collect { } }
        runCurrent()

        assertTrue(viewModel.loaded.value)
    }

    @Test
    fun `creating a group adds it and closes the dialog`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onCreateRequested()
        viewModel.onConfirmName("Banking")
        runCurrent()

        assertEquals(listOf("Banking"), repository.stored.value.map { it.name })
        assertNull(viewModel.dialog.value)
        assertNull(viewModel.nameError.value)
    }

    @Test
    fun `a blank name is refused and the dialog stays open`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onCreateRequested()
        viewModel.onConfirmName("   ")
        runCurrent()

        assertEquals(emptyList<CredentialGroup>(), repository.stored.value)
        // Still open, so whatever else was typed is not thrown away by the rejection.
        assertNotNull(viewModel.dialog.value)
        assertNotNull(viewModel.nameError.value)
    }

    @Test
    fun `a name differing only in case is refused, and names the spelling that exists`() =
        runTest(dispatcher) {
            repository.stored.value = listOf(CredentialGroup(id = 1, name = "Banking"))
            val viewModel = viewModel()

            viewModel.onCreateRequested()
            viewModel.onConfirmName("  banking ")
            runCurrent()

            assertEquals(1, repository.stored.value.size)
            // The stored spelling, not the typed one: the user needs to recognise what it clashed
            // with, and "banking already exists" would look like a bug when the list shows Banking.
            assertEquals("\"Banking\" already exists.", viewModel.nameError.value)
        }

    @Test
    fun `editing the name clears a previous rejection`() = runTest(dispatcher) {
        repository.stored.value = listOf(CredentialGroup(id = 1, name = "Banking"))
        val viewModel = viewModel()

        viewModel.onCreateRequested()
        viewModel.onConfirmName("Banking")
        runCurrent()
        assertNotNull(viewModel.nameError.value)

        viewModel.onNameEdited()

        assertNull(viewModel.nameError.value)
    }

    @Test
    fun `renaming a group changes the one row and nothing else`() = runTest(dispatcher) {
        repository.stored.value = listOf(
            CredentialGroup(id = 1, name = "Banking"),
            CredentialGroup(id = 2, name = "Work"),
        )
        val viewModel = viewModel()

        viewModel.onRenameRequested(CredentialGroup(id = 1, name = "Banking"))
        viewModel.onConfirmName("Finance")
        runCurrent()

        assertEquals(listOf("Finance", "Work"), repository.stored.value.map { it.name })
        assertNull(viewModel.dialog.value)
    }

    @Test
    fun `a group may be renamed to another spelling of itself`() = runTest(dispatcher) {
        val group = CredentialGroup(id = 1, name = "banking")
        repository.stored.value = listOf(group)
        val viewModel = viewModel()

        viewModel.onRenameRequested(group)
        viewModel.onConfirmName("Banking")
        runCurrent()

        // A correction, not a collision: the clash check has to ignore the group's own row.
        assertEquals(listOf("Banking"), repository.stored.value.map { it.name })
        assertNull(viewModel.nameError.value)
    }

    @Test
    fun `renaming onto another group's name is refused`() = runTest(dispatcher) {
        val banking = CredentialGroup(id = 1, name = "Banking")
        repository.stored.value = listOf(banking, CredentialGroup(id = 2, name = "Work"))
        val viewModel = viewModel()

        viewModel.onRenameRequested(banking)
        viewModel.onConfirmName("work")
        runCurrent()

        assertEquals(listOf("Banking", "Work"), repository.stored.value.map { it.name })
        assertEquals("\"Work\" already exists.", viewModel.nameError.value)
    }

    @Test
    fun `deleting removes the group`() = runTest(dispatcher) {
        val banking = CredentialGroup(id = 1, name = "Banking", credentialCount = 4)
        repository.stored.value = listOf(banking)
        val viewModel = viewModel()

        viewModel.onDeleteRequested(banking)
        viewModel.onConfirmDelete()
        runCurrent()

        assertEquals(emptyList<CredentialGroup>(), repository.stored.value)
        assertNull(viewModel.dialog.value)
        // What happens to the four credentials is not asserted here on purpose: it is enforced by
        // ON DELETE SET NULL, so it is proved against a real database in CredentialsMigrationTest
        // rather than against a fake that could agree with a broken schema.
    }

    @Test
    fun `confirming a delete does nothing when a name dialog is open`() = runTest(dispatcher) {
        repository.stored.value = listOf(CredentialGroup(id = 1, name = "Banking"))
        val viewModel = viewModel()

        viewModel.onCreateRequested()
        viewModel.onConfirmDelete()
        runCurrent()

        // The two dialogs share one state field, so the delete path has to check which is open
        // rather than assume. Getting this wrong deletes a group the user never selected.
        assertEquals(listOf("Banking"), repository.stored.value.map { it.name })
    }
}
