package com.vaultkeeper.app.presentation.credential.list

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.CredentialRepository
import com.vaultkeeper.app.domain.usecase.DeleteCredentialUseCase
import com.vaultkeeper.app.domain.usecase.SearchCredentialsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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

    private class FakeCredentialRepository : CredentialRepository {
        val stored = MutableStateFlow<List<Credential>>(emptyList())

        override fun observeAll(): Flow<List<Credential>> = stored

        override fun search(query: String): Flow<List<Credential>> = stored.map { list ->
            list.filter {
                it.siteName.contains(query, ignoreCase = true) ||
                    it.siteUrl.orEmpty().contains(query, ignoreCase = true) ||
                    it.username.contains(query, ignoreCase = true)
            }
        }

        override fun observeById(id: Long): Flow<Credential?> =
            stored.map { list -> list.find { it.id == id } }

        override suspend fun getById(id: Long): Credential? = stored.value.find { it.id == id }

        override suspend fun add(credential: Credential): Long {
            stored.value += credential
            return credential.id
        }

        override suspend fun update(credential: Credential) {
            stored.value = stored.value.map { if (it.id == credential.id) credential else it }
        }

        override suspend fun delete(id: Long) {
            stored.value = stored.value.filterNot { it.id == id }
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeCredentialRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.stored.value = listOf(
            credential(id = 1, siteName = "Bank", username = "alice", updatedAt = 300L),
            credential(id = 2, siteName = "apple", username = "bob", updatedAt = 100L),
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
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = "https://$siteName.example",
        username = username,
        password = "pw-$id",
        createdAtEpochMillis = 0L,
        updatedAtEpochMillis = updatedAt,
    )

    private fun viewModel() = CredentialListViewModel(
        searchCredentials = SearchCredentialsUseCase(repository),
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
}
