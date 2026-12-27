package com.vaultkeeper.app.presentation.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.presentation.components.LoadingCards
import com.vaultkeeper.app.presentation.components.StayAtTop
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Where groups are made. Keeping creation here rather than in the credential form is the
// whole point of the redesign: a group is something the user decides to have, named once and
// deliberately, instead of a string that came into existence because it was typed into a field
// while saving a password. The credential form now only picks from what this screen produced.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupListScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupListViewModel = hiltViewModel(),
) {
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    val nameError by viewModel.nameError.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Groups") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = viewModel::onCreateRequested) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = "New group",
                )
            }
        },
    ) { innerPadding ->
        if (!loaded) {
            LoadingCards(lines = listOf(16.dp, 16.dp), modifier = Modifier.padding(innerPadding))
        } else if (groups.isEmpty()) {
            EmptyState(modifier = Modifier.padding(innerPadding))
        } else {
            val listState = rememberLazyListState()
            val rows = groups // Read here and not inside the list. See StayAtTop.
            StayAtTop(listState, contents = rows)
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 88.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows, key = { it.id }) { group ->
                    GroupRow(
                        group = group,
                        onRename = { viewModel.onRenameRequested(group) },
                        onDelete = { viewModel.onDeleteRequested(group) },
                    )
                }
            }
        }
    }

    when (val current = dialog) {
        null -> Unit

        GroupDialog.Create -> NameDialog(
            title = "New group",
            initialName = "",
            confirmLabel = "Create",
            error = nameError,
            onNameEdited = viewModel::onNameEdited,
            onConfirm = viewModel::onConfirmName,
            onDismiss = viewModel::onDialogDismissed,
        )

        is GroupDialog.Rename -> NameDialog(
            title = "Rename group",
            initialName = current.group.name,
            confirmLabel = "Rename",
            error = nameError,
            onNameEdited = viewModel::onNameEdited,
            onConfirm = viewModel::onConfirmName,
            onDismiss = viewModel::onDialogDismissed,
        )

        is GroupDialog.ConfirmDelete -> DeleteDialog(
            group = current.group,
            onConfirm = viewModel::onConfirmDelete,
            onDismiss = viewModel::onDialogDismissed,
        )
    }
}

@Composable
private fun GroupRow(
    group: CredentialGroup,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = group.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    // Counted in SQL, never cached: see GroupDao.
                    text = credentialCount(group.credentialCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRename) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit),
                    contentDescription = "Rename ${group.name}",
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = "Delete ${group.name}",
                )
            }
        }
    }
}

private fun credentialCount(count: Int): String = when (count) {
    0 -> "Empty"
    1 -> "1 credential"
    else -> "$count credentials"
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "No groups yet.\nTap + to make one, then file credentials into it.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The create and rename dialog, which are the same dialog with different words.
 *
 * The typed name is local `remember` state and is passed to the ViewModel only on confirm, the same
 * shape the PIN pad uses: state that belongs to a control that is about to disappear has no reason
 * to live in a ViewModel field. `error` comes the other way, because rejecting a name is a decision
 * made in domain -- the dialog is told, it does not decide.
 */
@Composable
private fun NameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    error: String?,
    onNameEdited: () -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    onNameEdited()
                },
                label = { Text("Name") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Confirms a delete, and says plainly what survives it.
 *
 * The count is spelled out because "delete Banking" reads as though the four passwords in Banking
 * are about to go with it. They are not -- the foreign key sets their group to null -- and a user
 * cannot be expected to know that from the schema.
 */
@Composable
private fun DeleteDialog(
    group: CredentialGroup,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"${group.name}\"?") },
        text = {
            Text(
                if (group.credentialCount == 0) {
                    "The group is empty, so nothing else changes."
                } else {
                    "Its ${credentialCount(group.credentialCount).lowercase()} will not be " +
                        "deleted -- they move to Ungrouped."
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete group") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Preview(showBackground = true)
@Composable
private fun GroupRowPreview() {
    VaultKeeperTheme {
        GroupRow(
            group = CredentialGroup(id = 1, name = "Banking", credentialCount = 4),
            onRename = {},
            onDelete = {},
        )
    }
}
