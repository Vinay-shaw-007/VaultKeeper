package com.vaultkeeper.app.presentation.csv

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.domain.usecase.CsvCheck
import com.vaultkeeper.app.domain.usecase.CsvImport
import com.vaultkeeper.app.domain.usecase.ImportPasswordCsvUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where the import has got to. One of these at a time, and each is its own page on the screen. */
sealed interface CsvImportUiState {

    /** Nothing chosen yet, or something that turned out not to be usable. */
    data class Start(val problem: String? = null) : CsvImportUiState

    data object Checking : CsvImportUiState

    data class Ready(val uri: String, val found: CsvCheck.Usable) : CsvImportUiState

    /** [progress] runs from 0 to 1. */
    data class Importing(val progress: Float) : CsvImportUiState

    data class Finished(
        val uri: String,
        val found: CsvCheck.Usable,
        val result: CsvImport.Done,
        val file: LeftoverFile = LeftoverFile.THERE,
    ) : CsvImportUiState
}

/** What has become of the file the passwords came from. */
enum class LeftoverFile { THERE, DELETED, REFUSED }

// LEARN: What is held between the check and the import is the file's address and a few counts, never
// its contents. See ImportPasswordCsvUseCase for why the file is read twice.
@HiltViewModel
class CsvImportViewModel @Inject constructor(
    private val importCsv: ImportPasswordCsvUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow<CsvImportUiState>(CsvImportUiState.Start())
    val state: StateFlow<CsvImportUiState> = _state.asStateFlow()

    fun onFileChosen(uri: String) {
        _state.value = CsvImportUiState.Checking
        viewModelScope.launch {
            _state.value = when (val check = importCsv.check(uri)) {
                is CsvCheck.Usable -> CsvImportUiState.Ready(uri, check)
                is CsvCheck.Unusable -> CsvImportUiState.Start(check.reason)
            }
        }
    }

    fun onImport() {
        val ready = _state.value as? CsvImportUiState.Ready ?: return
        _state.value = CsvImportUiState.Importing(progress = 0f)
        viewModelScope.launch {
            val result = importCsv(ready.uri) { done ->
                // From a background thread, and possibly just after the last word has been said.
                _state.update { if (it is CsvImportUiState.Importing) it.copy(progress = done) else it }
            }
            _state.value = when (result) {
                is CsvImport.Done -> CsvImportUiState.Finished(ready.uri, ready.found, result)
                is CsvImport.Failed -> CsvImportUiState.Start(result.reason)
            }
        }
    }

    fun onDeleteFile() {
        val finished = _state.value as? CsvImportUiState.Finished ?: return
        viewModelScope.launch {
            val deleted = importCsv.deleteFile(finished.uri)
            _state.value = finished.copy(
                file = if (deleted) LeftoverFile.DELETED else LeftoverFile.REFUSED,
            )
        }
    }
}
