package com.vaultkeeper.app.presentation.update

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: The question itself is Google's and is drawn by the Play Store, so what is here is only when
// to ask it, and the card for afterwards. The card is needed because an update of this kind is
// downloaded in the background and then waits: Android cannot replace an app that is running, and
// closing a password manager under somebody's hands is for them to decide.
/** Asks about a newer version when it is time to, and offers to install one that is ready. */
@Composable
fun UpdatePrompt(modifier: Modifier = Modifier, viewModel: UpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Nothing to do with the answer. A yes shows up as a download, and a no needs no reply.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(state.ask) {
        if (state.ask) lifecycle.withResumed { viewModel.onAsk(launcher) }
    }
    if (state.ready) {
        UpdateReadyCard(
            failed = state.failed,
            onInstall = viewModel::onInstall,
            onPostpone = viewModel::onPostpone,
            modifier = modifier,
        )
    }
}

@Composable
internal fun UpdateReadyCard(
    failed: Boolean,
    onInstall: () -> Unit,
    onPostpone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)) {
            Text(
                text = if (failed) {
                    "The update couldn't be installed. Try again, or update VaultKeeper in the Play Store."
                } else {
                    "The new version is ready. VaultKeeper restarts to install it, and your vault stays as it is."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = onPostpone) { Text("Later") }
                TextButton(onClick = onInstall) { Text("Restart") }
            }
        }
    }
}

@Preview
@Composable
private fun UpdateReadyCardPreview() {
    VaultKeeperTheme { UpdateReadyCard(failed = false, onInstall = {}, onPostpone = {}) }
}
