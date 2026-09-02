package com.vaultkeeper.app.presentation.credential.detail

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.vaultkeeper.app.domain.model.Credential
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
                    credential?.let { loaded ->
                        IconButton(onClick = { onEdit(loaded.id) }) {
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
        val loaded = credential
        if (loaded == null) {
            Text(
                text = "Credential not found.",
                modifier = Modifier.padding(innerPadding).padding(16.dp),
            )
        } else {
            CredentialDetailContent(
                credential = loaded,
                onCopyUsername = viewModel::copyUsername,
                onCopyPassword = viewModel::copyPassword,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@Composable
private fun CredentialDetailContent(
    credential: Credential,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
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
                    text = if (passwordVisible) credential.password else "••••••••••",
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .weight(1f)
                        // The "Password" label above already names the field, so this only has to
                        // carry the value -- and ten bullet characters are not a value.
                        .clearAndSetSemantics {
                            contentDescription =
                                if (passwordVisible) credential.password else "Hidden"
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
            credential = Credential(
                id = 1,
                siteName = "GitHub",
                siteUrl = "https://github.com",
                username = "vinay@example.com",
                password = "s3cr3t-p4ssw0rd",
                updatedAtEpochMillis = System.currentTimeMillis() - DateUtils.HOUR_IN_MILLIS,
            ),
            onCopyUsername = {},
            onCopyPassword = {},
        )
    }
}
