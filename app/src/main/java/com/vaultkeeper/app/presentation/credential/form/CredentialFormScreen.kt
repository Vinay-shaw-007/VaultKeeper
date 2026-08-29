package com.vaultkeeper.app.presentation.credential.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: One screen for add and edit, because the two differ only in whether fields start empty.
// Splitting them would duplicate the validation, the generator wiring and the save path, and the
// duplicates would drift. The caller passes credentialId as a plain Long? rather than handing over
// a NavBackStackEntry, which is what keeps this composable previewable.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CredentialFormScreen(
    credentialId: Long?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CredentialFormViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(credentialId) { viewModel.load(credentialId) }
    LaunchedEffect(Unit) { viewModel.saved.collect { onDone() } }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(if (state.editing) "Edit credential" else "New credential") },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        CredentialFormContent(
            state = state,
            onSiteNameChange = viewModel::onSiteNameChange,
            onSiteUrlChange = viewModel::onSiteUrlChange,
            onUsernameChange = viewModel::onUsernameChange,
            onPasswordChange = viewModel::onPasswordChange,
            onGeneratePassword = viewModel::onGeneratePassword,
            onSave = viewModel::onSave,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
private fun CredentialFormContent(
    state: CredentialFormState,
    onSiteNameChange: (String) -> Unit,
    onSiteUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onGeneratePassword: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Local, and deliberately not rememberSaveable: saved instance state is persisted by the
    // framework, and "the password is currently visible" is not worth writing to disk.
    var passwordVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OutlinedTextField(
            value = state.siteName,
            onValueChange = onSiteNameChange,
            label = { Text("Site name") },
            supportingText = { Text("Optional") },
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

        OutlinedTextField(
            value = state.username,
            onValueChange = onUsernameChange,
            label = { Text("Username") },
            supportingText = { Text("Required") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = { Text("Password") },
            supportingText = { Text("Required") },
            singleLine = true,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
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
            },
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedButton(onClick = onGeneratePassword, modifier = Modifier.fillMaxWidth()) {
            Text("Generate password")
        }

        Button(
            onClick = onSave,
            enabled = state.canSave && !state.loading,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save")
        }
    }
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
                urlError = "Not a valid URL",
            ),
            onSiteNameChange = {},
            onSiteUrlChange = {},
            onUsernameChange = {},
            onPasswordChange = {},
            onGeneratePassword = {},
            onSave = {},
        )
    }
}
