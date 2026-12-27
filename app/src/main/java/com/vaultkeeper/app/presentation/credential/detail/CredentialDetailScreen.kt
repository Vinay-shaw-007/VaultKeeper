package com.vaultkeeper.app.presentation.credential.detail

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.totp.TotpKey
import com.vaultkeeper.app.presentation.components.LoadingFields
import com.vaultkeeper.app.presentation.components.LoadingLine
import com.vaultkeeper.app.presentation.components.rememberSecondTicker
import com.vaultkeeper.app.presentation.components.spacedCode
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
                readExtras = viewModel::readExtras,
                onCopyUsername = viewModel::copyUsername,
                onCopyPassword = viewModel::copyPassword,
                onCopyCode = viewModel::copyCode,
                onCopyNotes = viewModel::copyNotes,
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
    readExtras: suspend () -> CredentialExtras?,
    onCopyUsername: () -> Unit,
    onCopyPassword: () -> Unit,
    onCopyCode: (String) -> Unit,
    onCopyNotes: (String) -> Unit,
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
    // These are read as soon as the page opens, unlike the password. A code is for typing in now and
    // is worth nothing half a minute later, and notes behind a button are notes nobody reads. Kept
    // here and not in the ViewModel for the same reason as the password: that one outlives a lock.
    var extras by remember { mutableStateOf<CredentialExtras?>(null) }
    LaunchedEffect(credential.updatedAtEpochMillis) {
        extras = if (credential.hasNotes || credential.hasTotp) readExtras() else null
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

        LabelledField("Password") {
            Row(verticalAlignment = Alignment.CenterVertically) {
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

        if (credential.hasTotp) {
            LabelledField("One-time code") {
                val key = extras?.totp
                when {
                    extras == null -> LoadingLine()
                    key == null -> UnreadableText()
                    else -> OneTimeCode(key, onCopyCode)
                }
            }
        }

        if (credential.hasNotes) {
            LabelledField("Notes") {
                val current = extras
                when {
                    current == null -> LoadingLine()
                    CredentialField.NOTES in current.unreadable -> UnreadableText()
                    else -> Row {
                        Text(
                            text = current.notes,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f).padding(top = 4.dp),
                        )
                        CopyButton("Copy notes") { onCopyNotes(current.notes) }
                    }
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

@Composable
private fun LabelledField(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun UnreadableText() {
    Text(
        text = "This can't be read. Edit the entry to replace it.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

/** The code for this moment and how long it has left. */
@Composable
private fun OneTimeCode(key: TotpKey, onCopy: (String) -> Unit) {
    val now by rememberSecondTicker()
    val code = key.codeAt(now)
    val left = key.secondsLeftAt(now)
    // Red when there is hardly time to type it in, so that people wait for the next one.
    val colour = if (left <= HURRY_SECONDS) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = spacedCode(code),
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .weight(1f)
                // Digit by digit. As a number it would be read out as so many thousand.
                .clearAndSetSemantics { contentDescription = code.toList().joinToString(" ") },
        )
        CircularProgressIndicator(
            progress = { left.toFloat() / key.periodSeconds },
            color = colour,
            strokeWidth = 3.dp,
            modifier = Modifier.size(20.dp).clearAndSetSemantics { },
        )
        Text(
            text = "${left}s",
            style = MaterialTheme.typography.bodyMedium,
            color = colour,
            textAlign = TextAlign.End,
            modifier = Modifier
                .widthIn(min = 36.dp)
                .clearAndSetSemantics { contentDescription = "$left seconds left" },
        )
        CopyButton("Copy one-time code") { onCopy(code) }
    }
}

@Composable
private fun CopyButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_content_copy),
            contentDescription = description,
        )
    }
}

private const val HURRY_SECONDS = 5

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
                hasNotes = true,
                hasTotp = true,
            ),
            links = listOf(AutofillLink("com.example.git", "certificate", webHost = "", label = "Git Client")),
            onForgetLink = {},
            readPassword = { "s3cr3t-p4ssw0rd" },
            readExtras = {
                CredentialExtras(notes = "Recovery codes:\n1234-5678", totp = TotpKey("JBSWY3DPEHPK3PXP"))
            },
            onCopyCode = {},
            onCopyNotes = {},
            onCopyUsername = {},
            onCopyPassword = {},
        )
    }
}
