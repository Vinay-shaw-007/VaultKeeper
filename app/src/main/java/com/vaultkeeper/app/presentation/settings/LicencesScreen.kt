package com.vaultkeeper.app.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.R
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: One page: who wrote what, then the full texts below it. Nothing here opens or expands,
// because the people who come looking for a licence want to read it or search it, and everybody else
// is only passing through. It has no ViewModel. Nothing on it depends on the vault or can change.
//
// Each paragraph is a list item of its own, so the 11 KB of Apache licence at the bottom costs
// nothing until somebody scrolls that far, and a screen reader moves through it a paragraph at a
// time instead of being handed all of it as one element.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicencesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val texts = remember(resources) {
        OpenSourceNotices.texts.map { text ->
            val raw = resources.openRawResource(text.resource).bufferedReader().use { it.readText() }
            text.title to licenceParagraphs(raw)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Open-source licences") },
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
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "VaultKeeper is built with the work of these projects. Their licences " +
                        "are printed in full below.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(OpenSourceNotices.all) { NoticeRow(it) }
            texts.forEach { (title, paragraphs) ->
                item { TextTitle(title) }
                items(paragraphs) {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeRow(notice: OpenSourceNotice) {
    // Merged, so that it is announced as one entry and not as three loose lines.
    Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(text = notice.name, style = MaterialTheme.typography.titleSmall)
        Text(
            text = "${notice.owner}\n${notice.licence}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TextTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(top = 24.dp)
            .semantics { heading() },
    )
}

@Preview(showBackground = true)
@Composable
private fun LicencesScreenPreview() {
    VaultKeeperTheme { LicencesScreen(onBack = {}) }
}
