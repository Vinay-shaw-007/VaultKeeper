package com.vaultkeeper.app.presentation.credential.detail

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.presentation.components.LoadingFields
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: Read-only by design. Editing lives behind an explicit action rather than in-place fields,
// so a stray tap on a detail screen can never silently rewrite a stored credential -- and the
// password is masked here even though the user just authenticated, because shoulder-surfing does
// not care that the vault is unlocked.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CredentialDetailScreen(
    credentialId: Long?,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CredentialDetailViewModel = hiltViewModel(),
) {
    val credential by viewModel.credential.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val links by viewModel.links.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(credentialId) { viewModel.load(credentialId) }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(credential?.displayName ?: "Credential") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    credential?.let { current ->
                        IconButton(onClick = { onEdit(current.id) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit),
                                contentDescription = "Edit",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val current = credential
        if (current == null) {
            // "Not found" is a claim about the vault, and before the first read this screen has
            // nothing to base it on.
            if (loaded) {
                Text(
                    text = "Credential not found.",
                    modifier = Modifier.padding(innerPadding).padding(16.dp),
                )
            } else {
                LoadingFields(modifier = Modifier.padding(innerPadding))
            }
        } else {
            CredentialDetailContent(
                credential = current,
                links = links,
                onForgetLink = viewModel::forgetLink,
                readPassword = viewModel::readPassword,
                onCopyUsername = viewModel::copyUsername,
                onCopyPassword = viewModel::copyPassword,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@Composable
private fun CredentialDetailContent(
    credential: CredentialSummary,
    links: List<AutofillLink>,
    onForgetLink: (AutofillLink) -> Unit,
    readPassword: suspend () -> String?,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    // Decrypted when the eye is tapped and dropped when it is tapped again. `remember`, so it dies
    // with this screen and is never written to saved instance state. Keyed on updatedAt as well, so
    // an edit cannot leave the old password on show.
    var password by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(passwordVisible, credential.updatedAtEpochMillis) {
        password = if (passwordVisible) readPassword() else null
        if (password == null) passwordVisible = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        DetailField(label = "Site", value = credential.siteName.ifBlank { EMPTY_FIELD })
        DetailField(label = "URL", value = credential.siteUrl?.ifBlank { null } ?: EMPTY_FIELD)
        DetailField(label = "Group", value = credential.group?.name ?: EMPTY_FIELD)
        DetailField(label = "Username", value = credential.username)

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Password",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = password ?: "••••••••••",
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .weight(1f)
                        // The "Password" label above already names the field, so this only has to
                        // carry the value -- and ten bullet characters are not a value.
                        .clearAndSetSemantics {
                            contentDescription = password ?: "Hidden"
                        },
                )
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        painter = painterResource(
                            if (passwordVisible) {
                                R.drawable.ic_visibility_off
                            } else {
                                R.drawable.ic_visibility
                            },
                        ),
                        contentDescription = if (passwordVisible) {
                            "Hide password"
                        } else {
                            "Show password"
                        },
                    )
                }
            }
        }

        HorizontalDivider()

        OutlinedButton(onClick = onCopyUsername, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painter = painterResource(R.drawable.ic_content_copy),
                contentDescription = null,
            )
            Text(text = "Copy username", modifier = Modifier.padding(start = 8.dp))
        }

        OutlinedButton(onClick = onCopyPassword, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painter = painterResource(R.drawable.ic_content_copy),
                contentDescription = null,
            )
            Text(text = "Copy password", modifier = Modifier.padding(start = 8.dp))
        }

        if (links.isNotEmpty()) RememberedFor(links, onForgetLink)

        Text(
            text = "Updated " + DateUtils.getRelativeTimeSpanString(
                credential.updatedAtEpochMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Where autofill suggests this login because it was picked or saved there. */
@Composable
private fun RememberedFor(links: List<AutofillLink>, onForget: (AutofillLink) -> Unit) {
    Column {
        Text(
            text = "Suggested in",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        links.forEach { link ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = link.label, style = MaterialTheme.typography.bodyLarge)
                    val address = listOf(link.packageName, link.webHost)
                        .filter { it.isNotEmpty() && it != link.label }
                        .joinToString("  ·  ")
                    if (address.isNotEmpty()) {
                        Text(
                            text = address,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { onForget(link) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Stop suggesting in ${link.label}",
                    )
                }
            }
        }
    }
}

// The dash the three call sites above pass for a missing value, named so the semantics override
// below and those call sites cannot drift apart.
private const val EMPTY_FIELD = "-"

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            // The dash is a typographic placeholder for an empty field. Sighted, it reads as
            // "nothing here"; spoken, it is either silence or the word "dash", neither of which
            // tells a screen-reader user that the field exists and is simply unset.
            modifier = if (value == EMPTY_FIELD) {
                Modifier.clearAndSetSemantics { contentDescription = "Not set" }
            } else {
                Modifier
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CredentialDetailContentPreview() {
    VaultKeeperTheme {
        CredentialDetailContent(
            credential = CredentialSummary(
                id = 1,
                siteName = "GitHub",
                siteUrl = "https://github.com",
                username = "vinay@example.com",
                updatedAtEpochMillis = System.currentTimeMillis() - DateUtils.HOUR_IN_MILLIS,
            ),
            links = listOf(AutofillLink("com.example.git", "certificate", webHost = "", label = "Git Client")),
            onForgetLink = {},
            readPassword = { "s3cr3t-p4ssw0rd" },
            onCopyUsername = {},
            onCopyPassword = {},
        )
    }
}
