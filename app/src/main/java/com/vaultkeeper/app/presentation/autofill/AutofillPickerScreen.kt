package com.vaultkeeper.app.presentation.autofill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.PickedLogin
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.presentation.components.LoadingCards
import com.vaultkeeper.app.presentation.components.Notice
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Drawn over somebody else's login form, so it starts by saying whose. That line is the
// protection against a look-alike app: VaultKeeper cannot tell whether an app is the bank it says
// it is, and the user can, provided somebody shows them its name before they choose and not after.
@Composable
fun AutofillPickerScreen(
    target: AutofillTarget,
    appName: String?,
    onPicked: (PickedLogin) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AutofillPickerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(target) { viewModel.load(target, appName) }
    LaunchedEffect(Unit) { viewModel.picked.collect(onPicked) }

    PickerContent(
        state = state,
        destination = Destination.of(target, appName),
        onQueryChange = viewModel::onQueryChange,
        onShowAll = viewModel::onShowAll,
        onRememberChange = viewModel::onRememberChange,
        onPick = viewModel::onPick,
        onCancel = onCancel,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerContent(
    state: AutofillPickerState,
    destination: Destination,
    onQueryChange: (String) -> Unit,
    onShowAll: () -> Unit,
    onRememberChange: (Boolean) -> Unit,
    onPick: (CredentialSummary) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Choose a login") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Cancel",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (!state.loaded) {
            Column(modifier = Modifier.padding(innerPadding)) {
                DestinationHeader(LEAD, destination, Modifier.padding(horizontal = 16.dp))
                LoadingCards(lines = listOf(24.dp, 20.dp))
            }
            return@Scaffold
        }

        val visible = state.visible
        val listState = rememberLazyListState()
        // The notice is above the logins, so for somebody who picked one further down it would appear
        // off screen, and the tap would seem to have done nothing.
        LaunchedEffect(state.unreadable) {
            if (state.unreadable != null) listState.animateScrollToItem(0)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "destination") { DestinationHeader(LEAD, destination) }

            if (state.all.isEmpty()) {
                item(key = "empty") {
                    Message("Your vault is empty. Add this login in VaultKeeper first.")
                }
                return@LazyColumn
            }

            state.unreadable?.let {
                item(key = "unreadable") {
                    Notice("The password for $it can't be read. Edit that entry in VaultKeeper to replace it.")
                }
            }
            if (state.matched.isEmpty()) {
                item(key = "unmatched") {
                    Message(
                        "None of your logins match, so all of them are listed. Check that this is " +
                            "where you mean to sign in.",
                    )
                }
            }
            if (state.showingAll) {
                item(key = "search") {
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        label = { Text("Search logins") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.canRemember) {
                    item(key = "remember") {
                        RememberRow(state.remember, destination.name, onRememberChange)
                    }
                }
            }

            items(visible, key = { it.id }) { credential ->
                LoginRow(credential, enabled = !state.opening, onClick = { onPick(credential) })
            }

            if (visible.isEmpty()) item(key = "none") { Message("No logins found.") }
            if (!state.showingAll) {
                item(key = "more") {
                    TextButton(onClick = onShowAll) { Text("Show all logins") }
                }
            }
        }
    }
}

/**
 * Whether the login that is picked next should be suggested here from now on.
 *
 * Only on the full list. A login picked from the matches is suggested already.
 */
@Composable
private fun RememberRow(remember: Boolean, place: String, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = remember, role = Role.Checkbox, onValueChange = onChange),
    ) {
        // Null, so that the row is one thing to tap and one thing to announce.
        Checkbox(checked = remember, onCheckedChange = null)
        Text(
            text = "Suggest the login I pick for $place next time",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Composable
private fun LoginRow(credential: CredentialSummary, enabled: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                onClickLabel = "Fill with this login",
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = credential.displayName, style = MaterialTheme.typography.titleMedium)
            // The group as well, because one account on one site in two environments is what groups
            // are for, and without it those two rows are the same.
            Text(
                text = listOfNotNull(
                    credential.username.ifBlank { null },
                    credential.group?.name,
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

private const val LEAD = "Signing in to"

private val PREVIEW_LOGINS = listOf(
    CredentialSummary(id = 1, siteName = "GitHub", username = "alice@example.com"),
    CredentialSummary(id = 2, siteName = "GitHub", username = "alice-work"),
)

@Preview(showBackground = true)
@Composable
private fun PickerMatchedPreview() {
    VaultKeeperTheme {
        PickerContent(
            state = AutofillPickerState(loaded = true, matched = PREVIEW_LOGINS, all = PREVIEW_LOGINS),
            destination = Destination("github.com", "in Chrome", warning = null),
            onQueryChange = {},
            onShowAll = {},
            onRememberChange = {},
            onPick = {},
            onCancel = {},
        )
    }
}

@Preview(showBackground = true, name = "Nothing matched")
@Composable
private fun PickerUnmatchedPreview() {
    VaultKeeperTheme {
        PickerContent(
            state = AutofillPickerState(loaded = true, all = PREVIEW_LOGINS, canRemember = true),
            destination = Destination(
                name = "Example Mail",
                detail = "com.example.mail",
                warning = "This app says it is showing github.com. VaultKeeper can't check that, " +
                    "because it doesn't recognise the app as a web browser.",
            ),
            onQueryChange = {},
            onShowAll = {},
            onRememberChange = {},
            onPick = {},
            onCancel = {},
        )
    }
}
