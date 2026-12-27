package com.vaultkeeper.app.presentation.credential.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.DuplicateMatch
import com.vaultkeeper.app.domain.password.PasswordRecipe
import com.vaultkeeper.app.presentation.components.LoadingFields
import com.vaultkeeper.app.presentation.components.SecretField
import com.vaultkeeper.app.presentation.components.rememberSecondTicker
import com.vaultkeeper.app.presentation.components.spacedCode
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: One screen for add and edit, because the two differ only in whether fields start empty.
// Splitting them would duplicate the validation, the generator wiring and the save path, and the
// duplicates would drift. The caller passes credentialId as a plain Long? rather than handing over
// a NavBackStackEntry, which is what keeps this composable previewable.
//
// It is also what a login typed into another app is checked on before it is saved. [draft] is that
// login and [header] says where it came from.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CredentialFormScreen(
    credentialId: Long?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: () -> Unit = onDone,
    draft: CredentialDraft? = null,
    header: (@Composable () -> Unit)? = null,
    viewModel: CredentialFormViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(credentialId) { viewModel.load(credentialId) }
    LaunchedEffect(draft) { draft?.let(viewModel::prefill) }
    LaunchedEffect(Unit) { viewModel.saved.collect { onSaved() } }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            draft != null -> "Save this login"
                            credentialId != null -> "Edit credential"
                            else -> "New credential"
                        },
                    )
                },
                navigationIcon = {
                    // A cross when this is drawn over another app, where there is nothing to go
                    // back to but that app.
                    IconButton(onClick = onDone) {
                        Icon(
                            painter = painterResource(
                                if (draft != null) R.drawable.ic_close else R.drawable.ic_arrow_back,
                            ),
                            contentDescription = if (draft != null) "Don't save" else "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if ((credentialId != null || draft != null) && !state.stored) {
            LoadingFields(modifier = Modifier.padding(innerPadding))
            return@Scaffold
        }

        CredentialFormContent(
            state = state,
            header = header,
            // Until something else is typed, it is called by its package name.
            siteNameHint = "Android hides this app's name. Type one you'll recognise."
                .takeIf { draft != null && state.siteName == draft.target.packageName },
            onSiteNameChange = viewModel::onSiteNameChange,
            onSiteUrlChange = viewModel::onSiteUrlChange,
            onGroupChange = viewModel::onGroupChange,
            onUsernameChange = viewModel::onUsernameChange,
            onPasswordChange = viewModel::onPasswordChange,
            onNotesChange = viewModel::onNotesChange,
            onTotpChange = viewModel::onTotpChange,
            // A login that has just been used somewhere gets no generator: that password is the one
            // the other side knows, and one made up here would only stop it from working. It gets no
            // notes either. It is one quick question in the middle of something else.
            generator = Generator(
                recipe = { viewModel.generatorRecipe },
                generate = viewModel::generatePassword,
                onUsed = viewModel::onRecipeUsed,
            ).takeIf { draft == null },
            showExtras = draft == null,
            onSave = viewModel::onSave,
            // imePadding shortens the scrolling area to what is above the keyboard. Without it the
            // form believed it still had the whole screen, so Save sat behind the keyboard and
            // could not be scrolled to.
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
        )

        state.duplicatePrompt?.let { prompt ->
            DuplicateCredentialDialog(
                prompt = prompt,
                onUpdate = viewModel::onUpdateExisting,
                onSaveAnyway = viewModel::onSaveAnyway,
                onDismiss = {
                    viewModel.onDismissDuplicate()
                    // A login that is already stored exactly as it is leaves nothing to do here.
                    if (draft != null && prompt.identical) onDone()
                },
            )
        }
    }
}

@Composable
private fun CredentialFormContent(
    state: CredentialFormState,
    onSiteNameChange: (String) -> Unit,
    onSiteUrlChange: (String) -> Unit,
    onGroupChange: (CredentialGroup?) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onTotpChange: (String) -> Unit,
    generator: Generator?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    siteNameHint: String? = null,
    showExtras: Boolean = true,
) {
    val password = rememberReportingState(state.password, onPasswordChange)
    val totp = rememberReportingState(state.totp, onTotpChange)
    var generating by remember { mutableStateOf(false) }
    val needsPassword = state.passwordUnreadable && state.password.isEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        header?.invoke()

        OutlinedTextField(
            value = state.siteName,
            onValueChange = onSiteNameChange,
            label = { Text("Site name") },
            supportingText = { Text(siteNameHint ?: "Optional") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = state.siteUrl,
            onValueChange = onSiteUrlChange,
            label = { Text("URL") },
            isError = state.urlError != null,
            supportingText = { Text(state.urlError ?: "Optional") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )

        // Absent entirely until a group exists to pick, which is the point: groups are made on the
        // manage screen, so a picker here with nothing in it would be a row the user cannot use.
        if (state.availableGroups.isNotEmpty()) {
            GroupField(
                group = state.group,
                availableGroups = state.availableGroups,
                onGroupChange = onGroupChange,
            )
        }

        OutlinedTextField(
            value = state.username,
            onValueChange = onUsernameChange,
            label = { Text("Username") },
            supportingText = { Text("Required") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        SecretField(
            state = password,
            label = "Password",
            noun = "password",
            isError = needsPassword,
            supportingText = if (needsPassword) {
                "The stored password can't be read. Type it again to replace it."
            } else {
                "Required"
            },
        )

        if (generator != null) {
            OutlinedButton(onClick = { generating = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Generate password")
            }
        }

        if (showExtras) {
            SecretField(
                state = totp,
                label = "One-time code key",
                noun = "key",
                isError = state.totpError,
                supportingText = totpHint(state),
            )

            OutlinedTextField(
                value = state.notes,
                onValueChange = onNotesChange,
                label = { Text("Notes") },
                supportingText = {
                    Text(
                        if (CredentialField.NOTES in state.unreadableExtras && state.notes.isEmpty()) {
                            "The stored notes can't be read. They are kept unless you type new ones."
                        } else {
                            "Optional"
                        },
                    )
                },
                minLines = 2,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Button(
            onClick = onSave,
            enabled = state.canSave && !state.loading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save")
        }
    }

    if (generating && generator != null) {
        GeneratorDialog(
            initialRecipe = generator.recipe(),
            generate = generator.generate,
            onUse = { made, recipe ->
                password.setTextAndPlaceCursorAtEnd(made)
                generator.onUsed(recipe)
                generating = false
            },
            onDismiss = { generating = false },
        )
    }
}

/** What the generator dialog needs from outside. */
private class Generator(
    val recipe: () -> PasswordRecipe,
    val generate: (PasswordRecipe) -> String,
    val onUsed: (PasswordRecipe) -> Unit,
)

/**
 * The text of a [SecretField], which keeps its own and reports it.
 *
 * It takes [initial] once, when it is first drawn. That is why the form waits for the stored values
 * before drawing anything.
 */
@Composable
private fun rememberReportingState(initial: String, onChange: (String) -> Unit): TextFieldState {
    val state = remember { TextFieldState(initial) }
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { onChange(it) } }
    return state
}

/**
 * Says what the key does as soon as there is one. The site that gave it out asks for a code before it
 * switches anything on, so this is the moment somebody needs to see one, and the proof that the key
 * was copied whole.
 */
@Composable
private fun totpHint(state: CredentialFormState): String {
    val key = state.totpKey
    return when {
        key != null -> {
            val now by rememberSecondTicker()
            "The code right now is ${spacedCode(key.codeAt(now))}."
        }

        state.totpError ->
            "This isn't a setup key. A key has only letters and the digits 2 to 7, or it is a link " +
                "that starts with otpauth://totp."

        CredentialField.ONE_TIME_CODE in state.unreadableExtras ->
            "The stored key can't be read. It is kept unless you type a new one."

        else -> "Optional. For two-step login: paste the setup key the site shows next to its QR code."
    }
}

/**
 * Picks one of the groups the user has already made, or none.
 *
 * LEARN: Selection only -- no typing, no "create new" entry. Groups are created and named on the
 * manage screen, and keeping creation out of this form is what stopped a group from being invented
 * by a typo: under the previous design this was a free-text box, so "Bankng" silently became a
 * fourth group that looked like a real one in every list until somebody noticed.
 *
 * PrimaryNotEditable rather than PrimaryEditable, because a read-only anchor should open the menu
 * when tapped instead of raising a keyboard for a field that accepts no keys.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupField(
    group: CredentialGroup?,
    availableGroups: List<CredentialGroup>,
    onGroupChange: (CredentialGroup?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = group?.name ?: NO_GROUP_LABEL,
            onValueChange = {},
            readOnly = true,
            label = { Text("Group") },
            supportingText = { Text("Optional") },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(NO_GROUP_LABEL) },
                onClick = {
                    onGroupChange(null)
                    expanded = false
                },
            )
            availableGroups.forEach { candidate ->
                DropdownMenuItem(
                    text = { Text(candidate.name) },
                    onClick = {
                        onGroupChange(candidate)
                        expanded = false
                    },
                )
            }
        }
    }
}

private const val NO_GROUP_LABEL = "No group"

/**
 * The duplicate warning: what already exists, why it matched, and the three ways out.
 *
 * LEARN: Three buttons, not two. "Update or skip" is the obvious pair and it is one short, because
 * a *legitimate* near-duplicate exists in this app by design: the same username on the same host in
 * two different environments is exactly what the grouping feature is for. Without "Save anyway"
 * that pair would be unenterable, and a warning that cannot be overridden stops being a warning and
 * becomes a rule the user has to work around by renaming things.
 */
@Composable
private fun DuplicateCredentialDialog(
    prompt: DuplicatePrompt,
    onUpdate: () -> Unit,
    onSaveAnyway: () -> Unit,
    onDismiss: () -> Unit,
) {
    val existing = prompt.primary.existing

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("You already have this one") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(matchExplanation(prompt.primary))

                // The matched entry itself. No password, revealed or masked: this dialog exists to
                // identify a credential, and nothing here needs the secret to do that.
                Column {
                    Text(
                        text = existing.displayName,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = existing.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = existing.group?.let { "Group: ${it.name}" } ?: "No group",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                when {
                    prompt.identical ->
                        Text("Everything you typed already matches it, so there is nothing to save.")

                    prompt.canUpdate ->
                        Text(
                            "Updating it would change the " +
                                prompt.changes.joinToString(", ") { it.label } + ".",
                        )

                    else ->
                        Text("Saving will leave two entries that look the same.")
                }

                if (prompt.others > 0) {
                    Text(
                        text = if (prompt.others == 1) {
                            "1 other entry also matches."
                        } else {
                            "${prompt.others} other entries also match."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            when {
                prompt.identical -> TextButton(onClick = onDismiss) { Text("Keep existing") }
                prompt.canUpdate -> TextButton(onClick = onUpdate) { Text("Update") }
                else -> TextButton(onClick = onDismiss) { Text("Keep editing") }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (prompt.canUpdate && !prompt.identical) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
                TextButton(onClick = onSaveAnyway) { Text("Save anyway") }
            }
        },
    )
}

/** Says which criteria fired, because "this is a duplicate" without a reason is not checkable. */
private fun matchExplanation(match: DuplicateMatch): String = when {
    match.matchedOnPlace -> "VaultKeeper already has a login with this username here."

    match.matchedOnSiteName && match.matchedOnHost ->
        "The site name, the URL and the username all match an entry in your vault."

    match.matchedOnHost -> "The URL and the username match an entry in your vault."

    else -> "The site name and the username match an entry in your vault."
}

private val CredentialField.label: String
    get() = when (this) {
        CredentialField.SITE_NAME -> "site name"
        CredentialField.SITE_URL -> "URL"
        CredentialField.USERNAME -> "username"
        CredentialField.PASSWORD -> "password"
        CredentialField.GROUP -> "group"
        CredentialField.NOTES -> "notes"
        CredentialField.ONE_TIME_CODE -> "one-time code"
    }

@Preview(showBackground = true)
@Composable
private fun CredentialFormContentPreview() {
    VaultKeeperTheme {
        CredentialFormContent(
            state = CredentialFormState(
                siteName = "GitHub",
                siteUrl = "not a url",
                username = "vinay@example.com",
                password = "hunter2",
                group = CredentialGroup(id = 2, name = "Production"),
                availableGroups = listOf(
                    CredentialGroup(id = 1, name = "Development"),
                    CredentialGroup(id = 2, name = "Production"),
                ),
                urlError = "Not a valid URL",
            ),
            onSiteNameChange = {},
            onSiteUrlChange = {},
            onGroupChange = {},
            onUsernameChange = {},
            onPasswordChange = {},
            onNotesChange = {},
            onTotpChange = {},
            generator = Generator({ PasswordRecipe() }, { "" }, {}),
            onSave = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DuplicateCredentialDialogPreview() {
    VaultKeeperTheme {
        DuplicateCredentialDialog(
            prompt = DuplicatePrompt(
                primary = DuplicateMatch(
                    existing = Credential(
                        id = 4,
                        siteName = "GitHub",
                        siteUrl = "https://github.com",
                        username = "vinay@example.com",
                        password = "stored",
                        group = CredentialGroup(id = 2, name = "Production"),
                    ),
                    matchedOnSiteName = true,
                    matchedOnHost = true,
                ),
                others = 1,
                changes = setOf(CredentialField.PASSWORD, CredentialField.GROUP),
                canUpdate = true,
            ),
            onUpdate = {},
            onSaveAnyway = {},
            onDismiss = {},
        )
    }
}
