package com.vaultkeeper.app.presentation.csv

import com.vaultkeeper.app.domain.export.InMemoryDocumentStore
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.usecase.ImportPasswordCsvUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** JVM unit test: the steps of the import, in order, and what a wrong turn leads back to. */
@OptIn(ExperimentalCoroutinesApi::class)
class CsvImportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeCredentialRepository()
    private val documents = InMemoryDocumentStore().apply {
        files["good"] = "url,username,password\nhttps://a.com,x,y".toByteArray()
        files["bad"] = "nothing of the sort".toByteArray()
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = CsvImportViewModel(
        ImportPasswordCsvUseCase(repository, FakeGroupRepository(), documents, dispatcher),
    )

    @Test
    fun `choose, import, delete`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onFileChosen("good")
        assertEquals(CsvImportUiState.Checking, viewModel.state.value)
        advanceUntilIdle()
        assertTrue(viewModel.state.value is CsvImportUiState.Ready)
        assertTrue(repository.stored.value.isEmpty())

        viewModel.onImport()
        assertEquals(CsvImportUiState.Importing(0f), viewModel.state.value)
        advanceUntilIdle()
        val finished = viewModel.state.value as CsvImportUiState.Finished
        assertEquals(1, finished.result.added)
        assertEquals(LeftoverFile.THERE, finished.file)

        viewModel.onDeleteFile()
        advanceUntilIdle()
        assertEquals(LeftoverFile.DELETED, (viewModel.state.value as CsvImportUiState.Finished).file)
        assertTrue("good" !in documents.files)
    }

    @Test
    fun `the wrong file leads back to the start with a reason`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onFileChosen("bad")
        advanceUntilIdle()

        assertNotNull((viewModel.state.value as CsvImportUiState.Start).problem)
        assertTrue("bad" in documents.files)
    }

    @Test
    fun `a file that has gone by the time of the import adds nothing`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onFileChosen("good")
        advanceUntilIdle()
        documents.files.clear()

        viewModel.onImport()
        advanceUntilIdle()

        assertNotNull((viewModel.state.value as CsvImportUiState.Start).problem)
        assertTrue(repository.stored.value.isEmpty())
    }

    @Test
    fun `a file that will not be deleted is reported`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onFileChosen("good")
        advanceUntilIdle()
        viewModel.onImport()
        advanceUntilIdle()
        documents.files.clear()

        viewModel.onDeleteFile()
        advanceUntilIdle()

        assertEquals(LeftoverFile.REFUSED, (viewModel.state.value as CsvImportUiState.Finished).file)
    }
}
