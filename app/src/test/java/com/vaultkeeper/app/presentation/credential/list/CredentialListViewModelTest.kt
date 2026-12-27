package com.vaultkeeper.app.presentation.credential.list

import com.vaultkeeper.app.domain.backup.FakeBackupLog
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
import com.vaultkeeper.app.domain.usecase.RevealPasswordUseCase
import com.vaultkeeper.app.domain.usecase.SearchCredentialsUseCase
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Drives the combine() pipeline directly: a fake repository stands in for the database, and the
 * real use-cases sit in between, so what is asserted is the ViewModel's own filtering and sorting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CredentialListViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeCredentialRepository()
    private val groupRepository = FakeGroupRepository()

    private val production = CredentialGroup(id = 1, name = "Production")
    private val development = CredentialGroup(id = 2, name = "Development")
    private val backupLog = FakeBackupLog()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        groupRepository.stored.value = listOf(production, development)
        repository.stored.value = listOf(
            credential(id = 1, siteName = "Bank", username = "alice", updatedAt = 300L, group = production),
            credential(id = 2, siteName = "apple", username = "bob", updatedAt = 100L, group = development),
            credential(id = 3, siteName = "Carrier", username = "carol", updatedAt = 200L),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun credential(
        id: Long,
        siteName: String,
        username: String,
        updatedAt: Long,
        group: CredentialGroup? = null,
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = "https://$siteName.example",
        username = username,
        password = "pw-$id",
        group = group,
        createdAtEpochMillis = 0L,
        updatedAtEpochMillis = updatedAt,
    )

    private fun viewModel() = CredentialListViewModel(
        searchCredentials = SearchCredentialsUseCase(repository),
        getCredentialGroups = GetCredentialGroupsUseCase(groupRepository),
        deleteCredential = DeleteCredentialUseCase(repository),
        revealPassword = RevealPasswordUseCase(repository),
        backupLog = backupLog,
    )

    /**
     * `credentials` is a WhileSubscribed StateFlow, so it produces nothing until something
     * collects it. Every test starts a background collector to stand in for the screen.
     */
    private fun kotlinx.coroutines.test.TestScope.collecting(
        viewModel: CredentialListViewModel,
    ): CredentialListViewModel {
        backgroundScope.launch { viewModel.credentials.collect { } }
        runCurrent()
        return viewModel
    }

    @Test
    fun `browsing decrypts nothing and revealing decrypts one row`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())
        viewModel.onSearchQueryChange("a")
        runCurrent()
        assertEquals(emptyList<Long>(), repository.opened)

        assertEquals("pw-3", viewModel.readPassword(3))
        assertEquals(listOf(3L), repository.opened)
    }

    @Test
    fun `an unreadable password is reported as such and the list survives`() = runTest(dispatcher) {
        repository.unreadable += 2
        val viewModel = collecting(viewModel())

        assertNull(viewModel.readPassword(2))
        assertEquals(3, viewModel.credentials.value.size)
    }

    @Test
    fun `the list is not called empty before it has been read`() = runTest(dispatcher) {
        repository.stored.value = emptyList()
        val viewModel = viewModel()
        assertFalse(viewModel.loaded.value)

        collecting(viewModel)
        // The rows alone are not enough: the chips would arrive later and push the list down.
        assertFalse(viewModel.loaded.value)

        backgroundScope.launch { viewModel.groups.collect { } }
        runCurrent()
        assertFalse(viewModel.loaded.value)

        // Nor without the backup reminder, for the same reason.
        backgroundScope.launch { viewModel.backupReminder.collect { } }
        runCurrent()
        assertTrue(viewModel.loaded.value)
    }

    @Test
    fun `the backup reminder looks at the whole vault and goes away once there is a backup`() =
        runTest(dispatcher) {
            val viewModel = collecting(viewModel())
            backgroundScope.launch { viewModel.backupReminder.collect { } }
            viewModel.onSearchQueryChange("carol")
            runCurrent()
            assertEquals(3, viewModel.backupReminder.value?.unsaved)

            backupLog.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
            runCurrent()
            assertNull(viewModel.backupReminder.value)
        }

    @Test
    fun `not now puts the backup reminder away`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())
        backgroundScope.launch { viewModel.backupReminder.collect { } }
        runCurrent()

        viewModel.onReminderDismissed()
        runCurrent()

        assertNull(viewModel.backupReminder.value)
        assertTrue(backupLog.state.value.remindersOn)
    }

    @Test
    fun `NAME_ASC sorts case-insensitively by display name`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        viewModel.onSortOrderChange(SortOrder.NAME_ASC)
        runCurrent()

        // "apple" before "Bank" proves the comparison is not raw ASCII, where uppercase sorts first.
        assertEquals(listOf("apple", "Bank", "Carrier"), viewModel.credentials.value.map { it.siteName })
    }

    @Test
    fun `NAME_DESC reverses the name ordering`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        viewModel.onSortOrderChange(SortOrder.NAME_DESC)
        runCurrent()

        assertEquals(listOf("Carrier", "Bank", "apple"), viewModel.credentials.value.map { it.siteName })
    }

    @Test
    fun `UPDATED_RECENT puts the newest timestamp first`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        viewModel.onSortOrderChange(SortOrder.UPDATED_RECENT)
        runCurrent()

        assertEquals(listOf(300L, 200L, 100L), viewModel.credentials.value.map { it.updatedAtEpochMillis })
    }

    @Test
    fun `UPDATED_OLDEST puts the oldest timestamp first`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        viewModel.onSortOrderChange(SortOrder.UPDATED_OLDEST)
        runCurrent()

        assertEquals(listOf(100L, 200L, 300L), viewModel.credentials.value.map { it.updatedAtEpochMillis })
    }

    @Test
    fun `search filters reactively and clearing it restores the full list`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        viewModel.onSearchQueryChange("car")
        runCurrent()
        // Matches "Carrier" by name and "carol" by username -- one row, matched twice.
        assertEquals(listOf(3L), viewModel.credentials.value.map { it.id })

        viewModel.onSearchQueryChange("")
        runCurrent()
        assertEquals(3, viewModel.credentials.value.size)
    }

    @Test
    fun `search and sort apply together`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        viewModel.onSearchQueryChange("a")
        viewModel.onSortOrderChange(SortOrder.NAME_DESC)
        runCurrent()

        // Bank, apple and Carrier all contain "a" somewhere; ordering is the sort's job.
        assertEquals(listOf("Carrier", "Bank", "apple"), viewModel.credentials.value.map { it.siteName })
    }

    @Test
    fun `a new database emission flows through without any refresh call`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())

        repository.stored.value += credential(id = 4, siteName = "Zoo", username = "dave", updatedAt = 400L)
        runCurrent()

        assertEquals(4, viewModel.credentials.value.size)
    }

    @Test
    fun `requestDelete hides the row immediately and commits after the undo window`() =
        runTest(dispatcher) {
            val viewModel = collecting(viewModel())
            val target = viewModel.credentials.value.first { it.id == 1L }

            viewModel.requestDelete(target)
            runCurrent()

            assertEquals(listOf(2L, 3L), viewModel.credentials.value.map { it.id }.sorted())
            assertEquals(target, viewModel.pendingDeletion.value)
            // Still in the repository -- nothing has been written yet.
            assertEquals(3, repository.stored.value.size)

            advanceTimeBy(4_000)
            runCurrent()

            assertEquals(2, repository.stored.value.size)
            assertNull(viewModel.pendingDeletion.value)
        }

    @Test
    fun `undo inside the window restores the row and writes nothing`() = runTest(dispatcher) {
        val viewModel = collecting(viewModel())
        val target = viewModel.credentials.value.first { it.id == 1L }

        viewModel.requestDelete(target)
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()

        viewModel.undoDelete()
        runCurrent()

        assertNull(viewModel.pendingDeletion.value)
        assertEquals(3, viewModel.credentials.value.size)

        // Past the original deadline: the cancelled job must not fire late.
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(3, repository.stored.value.size)
    }

    /**
     * `sections` and `groups` are WhileSubscribed too, and the filter reconciliation rides on the
     * groups flow, so a test about it has to have a subscriber the way the screen does.
     */
    private fun kotlinx.coroutines.test.TestScope.collectingAll(
        viewModel: CredentialListViewModel,
    ): CredentialListViewModel {
        backgroundScope.launch { viewModel.credentials.collect { } }
        backgroundScope.launch { viewModel.sections.collect { } }
        backgroundScope.launch { viewModel.groups.collect { } }
        runCurrent()
        return viewModel
    }

    @Test
    fun `groups comes from the group repository, not from what credentials mention`() =
        runTest(dispatcher) {
            // Including one nothing is filed under: an empty group is still a group, which is the
            // whole reason it is a row rather than a name repeated on credentials.
            groupRepository.stored.value += CredentialGroup(id = 3, name = "Archive")
            val viewModel = collectingAll(viewModel())

            assertEquals(
                listOf("Archive", "Development", "Production"),
                viewModel.groups.value.map { it.name },
            )
        }

    @Test
    fun `filtering by a group narrows the list to that group`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.InGroup(production.id))
        runCurrent()

        assertEquals(listOf(1L), viewModel.credentials.value.map { it.id })
    }

    @Test
    fun `the filter survives the group being renamed`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.InGroup(production.id))
        runCurrent()
        groupRepository.rename(production.id, "Live")
        runCurrent()

        // The reason the filter holds an id and not a name: renaming a group on the manage screen
        // must not silently empty the list behind it.
        assertEquals(GroupFilter.InGroup(production.id), viewModel.options.value.filter)
        assertEquals(listOf(1L), viewModel.credentials.value.map { it.id })
    }

    @Test
    fun `Ungrouped selects only the rows carrying no group at all`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.Ungrouped)
        runCurrent()

        // The distinction a nullable String could not have expressed: this is not "no filter".
        assertEquals(listOf(3L), viewModel.credentials.value.map { it.id })
    }

    @Test
    fun `the group filter and the search box narrow together`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.InGroup(production.id))
        viewModel.onSearchQueryChange("bob")
        runCurrent()

        // bob is in Development, so the two filters leave nothing rather than one winning.
        assertEquals(emptyList<Long>(), viewModel.credentials.value.map { it.id })
    }

    @Test
    fun `sections are alphabetical with the ungrouped bucket last`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        assertEquals(
            listOf("Development", "Production", null),
            viewModel.sections.value.map { it.group?.name },
        )
    }

    @Test
    fun `rows keep the active sort order inside their section`() = runTest(dispatcher) {
        repository.stored.value += credential(
            id = 4,
            siteName = "Zoo",
            username = "dave",
            updatedAt = 400L,
            group = production,
        )
        val viewModel = collectingAll(viewModel())

        viewModel.onSortOrderChange(SortOrder.NAME_DESC)
        runCurrent()

        val section = viewModel.sections.value.single { it.group?.id == production.id }
        assertEquals(listOf("Zoo", "Bank"), section.credentials.map { it.siteName })
    }

    @Test
    fun `a filter whose group is deleted falls back to All`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.InGroup(production.id))
        runCurrent()
        assertEquals(listOf(1L), viewModel.credentials.value.map { it.id })

        // Deleted on the manage screen while this list sits behind it. Without the reconciliation
        // the user is left looking at an empty list filtered by a chip that is no longer drawn.
        groupRepository.delete(production.id)
        runCurrent()

        assertEquals(GroupFilter.All, viewModel.options.value.filter)
    }

    @Test
    fun `toggling a section collapses it and toggling again restores it`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())
        val key = viewModel.sections.value.first { it.group != null }.key

        viewModel.onToggleSection(key)
        assertEquals(setOf(key), viewModel.collapsedSections.value)

        viewModel.onToggleSection(key)
        assertEquals(emptySet<String>(), viewModel.collapsedSections.value)
    }

    @Test
    fun `the ungrouped bucket collapses like any other section`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        // It has no group and therefore no id, which is why the collapsed set is keyed by the
        // section's key rather than by a group id plus a sentinel for "none".
        viewModel.onToggleSection(CredentialSection.UNGROUPED_KEY)

        assertEquals(setOf("u:"), viewModel.collapsedSections.value)
    }
}
