package com.vaultkeeper.app.presentation.csv

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.usecase.CsvCheck
import com.vaultkeeper.app.domain.usecase.CsvImport
import com.vaultkeeper.app.presentation.components.LoadingCards
import com.vaultkeeper.app.presentation.components.Notice
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Moving in from another password manager, one step at a time: choose the file, see what is in
// it, bring it in, get rid of it. A screen of its own and not a third card on the backup screen,
// because each step replaces the one before.
//
// The last step matters as much as the others. A CSV of passwords is readable by anyone who opens
// it, and it has just been put in a folder that many apps can look into. So the screen does not end
// at "done", it ends with the offer to delete the file. What could not be brought along is said
// right there, while the file it is in still exists.
@Composable
fun CsvImportScreen(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CsvImportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Every kind of file, because what a CSV is called depends on which app saved it. Asking for
    // text/csv greys out half of them.
    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { viewModel.onFileChosen(it.toString()) } }

    CsvImportContent(
        state = state,
        onChooseFile = { openDocument.launch(arrayOf("*/*")) },
        onImport = viewModel::onImport,
        onDeleteFile = viewModel::onDeleteFile,
        onDone = onDone,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CsvImportContent(
    state: CsvImportUiState,
    onChooseFile: () -> Unit,
    onImport: () -> Unit,
    onDeleteFile: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Leaving would stop the import, and it is easy to do by accident in the minute a long list
    // takes. Nothing would be lost by it, but it would look as though the passwords were in.
    val importing = state is CsvImportUiState.Importing
    BackHandler(enabled = importing) { }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Import passwords") },
                navigationIcon = {
                    IconButton(onClick = onDone, enabled = !importing) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (state) {
                is CsvImportUiState.Start -> StartPage(state.problem, onChooseFile)
                CsvImportUiState.Checking -> LoadingCards(lines = listOf(24.dp, 16.dp))
                is CsvImportUiState.Ready -> ReadyPage(state.found, onImport, onChooseFile)
                is CsvImportUiState.Importing -> ImportingPage(state.progress)
                is CsvImportUiState.Finished -> FinishedPage(state, onDeleteFile, onDone)
            }
        }
    }
}

@Composable
private fun StartPage(problem: String?, onChooseFile: () -> Unit) {
    problem?.let { Notice(it) }
    Body(
        "Bring in your passwords from a browser or another password manager. Export them there " +
            "first: look for \"Export\" in its settings, and choose CSV if it asks for a format.",
    )
    Body("Nothing in your vault is changed or removed. Logins that are already here are skipped.")
    Button(onClick = onChooseFile, modifier = Modifier.fillMaxWidth()) { Text("Choose CSV file") }
}

@Composable
private fun ReadyPage(found: CsvCheck.Usable, onImport: () -> Unit, onChooseFile: () -> Unit) {
    Title("${logins(found.logins)} found")
    if (found.withoutPassword > 0) {
        Body(
            "${rows(found.withoutPassword)} without a password will be left out. Those are usually " +
                "notes, cards or passkeys.",
        )
    }
    if (found.unreadable > 0) {
        Body(
            "${rows(found.unreadable)} can't be read, because they have more columns than the " +
                "first line names. They will be left out.",
        )
    }
    if (found.withoutCodes > 0) Notice(codesLeftBehind(found.withoutCodes))
    Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
        Text("Import ${logins(found.logins)}")
    }
    OutlinedButton(onClick = onChooseFile, modifier = Modifier.fillMaxWidth()) {
        Text("Choose another file")
    }
}

@Composable
private fun ImportingPage(progress: Float) {
    Title("Encrypting your passwords")
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    Body("Each one is sealed by this phone's security chip, so a long list can take a minute or two.")
}

@Composable
private fun FinishedPage(
    state: CsvImportUiState.Finished,
    onDeleteFile: () -> Unit,
    onDone: () -> Unit,
) {
    val result = state.result
    Title(if (result.added == 0) "Nothing new to add" else "${logins(result.added)} added")
    if (result.alreadyThere > 0) Body("${logins(result.alreadyThere)} already here, so skipped.")
    if (result.completed > 0) {
        Body(
            "${logins(result.completed)} already here, and now ${if (result.completed == 1) "has" else "have"} " +
                "the notes or one-time code from the file.",
        )
    }
    if (result.besideAnother > 0) {
        Body(
            "${logins(result.besideAnother)} already here with a different password, note or one-time " +
                "code. Both are kept, so you can check which one is right and delete the other.",
        )
    }
    if (state.found.withoutCodes > 0 && state.file != LeftoverFile.DELETED) {
        Notice(codesLeftBehind(state.found.withoutCodes))
    }

    var confirming by rememberSaveable { mutableStateOf(false) }
    when (state.file) {
        LeftoverFile.THERE -> {
            Body("The CSV file is not encrypted. Anyone who opens it can read every password in it.")
            Button(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Delete the CSV file")
            }
            OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Keep it") }
        }

        LeftoverFile.DELETED -> {
            Body("The CSV file is deleted. If you made copies of it, delete those too.")
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }

        LeftoverFile.REFUSED -> {
            Notice(
                "VaultKeeper isn't allowed to delete the file from where it is kept. Please delete " +
                    "it yourself, because it holds every password in readable form.",
            )
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Delete the CSV file?") },
            text = {
                Text(
                    if (state.found.leavesSomethingBehind) {
                        "This can't be undone. What VaultKeeper left out is only in this file."
                    } else {
                        "This can't be undone. The passwords stay in VaultKeeper."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onDeleteFile()
                    },
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        // Announced, because each step replaces the last without the screen changing its name.
        modifier = Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun logins(count: Int): String = if (count == 1) "1 login" else "$count logins"

private fun rows(count: Int): String = if (count == 1) "1 row" else "$count rows"

private val CsvCheck.Usable.leavesSomethingBehind: Boolean
    get() = withoutPassword > 0 || unreadable > 0 || withoutCodes > 0

private fun codesLeftBehind(count: Int): String =
    "${logins(count)} ${if (count == 1) "has" else "have"} one-time codes of a kind VaultKeeper can't " +
        "make, such as Steam's. Keep the app you get those codes from."

@Preview(showBackground = true)
@Composable
private fun ReadyPreview() {
    VaultKeeperTheme {
        CsvImportContent(
            state = CsvImportUiState.Ready(
                uri = "",
                found = CsvCheck.Usable(logins = 132, withoutPassword = 3, unreadable = 1, withoutCodes = 5),
            ),
            onChooseFile = {},
            onImport = {},
            onDeleteFile = {},
            onDone = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FinishedPreview() {
    VaultKeeperTheme {
        CsvImportContent(
            state = CsvImportUiState.Finished(
                uri = "",
                found = CsvCheck.Usable(logins = 132, withoutPassword = 0, unreadable = 0, withoutCodes = 5),
                result = CsvImport.Done(added = 124, alreadyThere = 4, completed = 4, besideAnother = 2),
            ),
            onChooseFile = {},
            onImport = {},
            onDeleteFile = {},
            onDone = {},
        )
    }
}
