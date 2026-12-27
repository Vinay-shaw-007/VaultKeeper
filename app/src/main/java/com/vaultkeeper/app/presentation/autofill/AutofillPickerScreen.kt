package com.vaultkeeper.app.presentation.autofill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.presentation.components.LoadingCards
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Drawn over somebody else's login form, so it starts by saying whose. That line is the
// protection against a look-alike app: VaultKeeper cannot tell whether an app is the bank it says
// it is, and the user can, provided somebody shows them its name before they choose and not after.
@Composable
fun AutofillPickerScreen(
    target: AutofillTarget,
    appName: String?,
    onPicked: (Credential) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AutofillPickerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(target) { viewModel.load(target) }
    LaunchedEffect(Unit) { viewModel.picked.collect(onPicked) }

    PickerContent(
        state = state,
        destination = Destination.of(target, appName),
        onQueryChange = viewModel::onQueryChange,
        onShowAll = viewModel::onShowAll,
        onPick = viewModel::onPick,
        onCancel = onCancel,
        modifier = modifier,
    )
}

/** Who is about to be given a password, in words. */
private data class Destination(val name: String, val detail: String?, val warning: String?) {
    companion object {
        fun of(target: AutofillTarget, appName: String?): Destination {
            val app = appName ?: target.packageName
            return when {
                target.webDomain != null -> Destination(target.webDomain, "in $app", warning = null)
                target.unverifiedDomain != null -> Destination(
                    name = app,
                    detail = target.packageName,
                    warning = "This app says it is showing ${target.unverifiedDomain}. VaultKeeper " +
                        "can't check that, because it doesn't recognise the app as a web browser.",
                )
                else -> Destination(app, target.packageName.takeIf { it != app }, warning = null)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerContent(
    state: AutofillPickerState,
    destination: Destination,
    onQueryChange: (String) -> Unit,
    onShowAll: () -> Unit,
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
                DestinationHeader(destination, Modifier.padding(horizontal = 16.dp))
                LoadingCards(lines = listOf(24.dp, 20.dp))
            }
            return@Scaffold
        }

        val visible = state.visible
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "destination") { DestinationHeader(destination) }
            destination.warning?.let { item(key = "warning") { Notice(it) } }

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

@Composable
private fun DestinationHeader(destination: Destination, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(bottom = 8.dp).semantics(mergeDescendants = true) { }) {
        Text(
            text = "Signing in to",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = destination.name, style = MaterialTheme.typography.titleLarge)
        destination.detail?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
private fun Notice(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp),
        )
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
            state = AutofillPickerState(loaded = true, all = PREVIEW_LOGINS),
            destination = Destination(
                name = "Example Mail",
                detail = "com.example.mail",
                warning = "This app says it is showing github.com. VaultKeeper can't check that, " +
                    "because it doesn't recognise the app as a web browser.",
            ),
            onQueryChange = {},
            onShowAll = {},
            onPick = {},
            onCancel = {},
        )
    }
}
