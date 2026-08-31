package com.vaultkeeper.app.presentation.credential.list

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.GetCredentialGroupsUseCase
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
import org.junit.Assert.assertNull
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

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.stored.value = listOf(
            credential(id = 1, siteName = "Bank", username = "alice", updatedAt = 300L, group = "Production"),
            credential(id = 2, siteName = "apple", username = "bob", updatedAt = 100L, group = "Development"),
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
        group: String? = null,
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
        getCredentialGroups = GetCredentialGroupsUseCase(repository),
        deleteCredential = DeleteCredentialUseCase(repository),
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
            val target = repository.stored.value.first { it.id == 1L }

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
        val target = repository.stored.value.first { it.id == 1L }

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
    fun `groups lists every name in use and nothing for the ungrouped rows`() =
        runTest(dispatcher) {
            val viewModel = collectingAll(viewModel())

            assertEquals(listOf("Development", "Production"), viewModel.groups.value)
        }

    @Test
    fun `filtering by a group narrows the list to that group`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.Named("Production"))
        runCurrent()

        assertEquals(listOf(1L), viewModel.credentials.value.map { it.id })
    }

    @Test
    fun `the group filter matches case-insensitively`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.Named("production"))
        runCurrent()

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

        viewModel.onGroupFilterChange(GroupFilter.Named("Production"))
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
            viewModel.sections.value.map { it.group },
        )
    }

    @Test
    fun `rows keep the active sort order inside their section`() = runTest(dispatcher) {
        repository.stored.value += credential(
            id = 4,
            siteName = "Zoo",
            username = "dave",
            updatedAt = 400L,
            group = "Production",
        )
        val viewModel = collectingAll(viewModel())

        viewModel.onSortOrderChange(SortOrder.NAME_DESC)
        runCurrent()

        val production = viewModel.sections.value.single { it.group == "Production" }
        assertEquals(listOf("Zoo", "Bank"), production.credentials.map { it.siteName })
    }

    @Test
    fun `a filter whose group disappears falls back to All`() = runTest(dispatcher) {
        val viewModel = collectingAll(viewModel())

        viewModel.onGroupFilterChange(GroupFilter.Named("Production"))
        runCurrent()
        assertEquals(listOf(1L), viewModel.credentials.value.map { it.id })

        // The last Production credential is re-filed elsewhere, so the group ceases to exist.
        // Without the reconciliation this leaves an empty list filtered by a chip that is no
        // longer drawn -- a screen with no way back to the rest of the vault.
        repository.stored.value = repository.stored.value.map {
            if (it.id == 1L) it.copy(group = null) else it
        }
        runCurrent()

        assertEquals(GroupFilter.All, viewModel.options.value.filter)
        assertEquals(3, viewModel.credentials.value.size)
    }
}
