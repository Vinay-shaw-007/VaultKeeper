package com.vaultkeeper.app.presentation.audit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.password.AuditReport
import com.vaultkeeper.app.presentation.components.LoadingCards
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme

// LEARN: What to change first, and nothing that cannot be acted on: every row opens the entry it is
// about. There is no score. "Your security is 72%" tells nobody what to do next, and it drops when
// somebody adds a login, which is the one thing this app wants them to do.
//
// It also says what it did not look at. A page headed "Check passwords" that is empty reads as
// "you are safe", and a password that leaked last week from a site is on none of these lists.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordCheckScreen(
    onBack: () -> Unit,
    onOpenCredential: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PasswordCheckViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Check passwords") },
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
        Column(modifier = Modifier.padding(top = innerPadding.calculateTopPadding())) {
            // Always takes its height, or the page would jump when a check ends.
            Box(modifier = Modifier.fillMaxWidth().height(4.dp)) {
                state.progress?.let { progress ->
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
            val report = state.report
            if (report == null) {
                LoadingCards(lines = listOf(24.dp, 20.dp), header = true)
            } else {
                Report(
                    report = report,
                    onOpen = onOpenCredential,
                    bottomPadding = innerPadding.calculateBottomPadding(),
                )
            }
        }
    }
}

@Composable
private fun Report(
    report: AuditReport,
    onOpen: (Long) -> Unit,
    bottomPadding: Dp,
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Summary(report) }

        if (!report.strengthChecked) {
            item {
                Text(
                    text = "How easy they are to guess could not be checked on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (report.reused.isNotEmpty()) {
            heading(
                title = "Used more than once",
                why = "If one of these sites leaks its passwords, the others can be opened too.",
            )
            items(report.reused) { sharing ->
                EntriesCard(sharing, onOpen, title = "${sharing.size} logins share one password")
            }
        }
        if (report.weak.isNotEmpty()) {
            heading(
                title = "Easy to guess",
                why = "Common words, names, dates and patterns are what gets tried first.",
            )
            item { EntriesCard(report.weak, onOpen) }
        }
        if (report.unreadable.isNotEmpty()) {
            heading(
                title = "Can't be read",
                why = "These are damaged. Open each one and type its password again.",
            )
            item { EntriesCard(report.unreadable, onOpen) }
        }

        item {
            Text(
                text = "The check runs on this phone and nothing is sent anywhere. For the same reason " +
                    "it can't tell whether a password has turned up in a leak.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun Summary(report: AuditReport) {
    val passwords = if (report.checked == 1) "1 password" else "${report.checked} passwords"
    Text(
        text = when {
            report.checked == 0 && report.unreadable.isEmpty() -> "There are no passwords to check yet."
            report.clean && report.checked == 1 -> "Your password is hard to guess."
            report.clean -> "All $passwords are different and hard to guess."
            else -> "$passwords checked."
        },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

private fun LazyListScope.heading(title: String, why: String) {
    item {
        Column(modifier = Modifier.padding(top = 16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = why,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EntriesCard(
    entries: List<CredentialSummary>,
    onOpen: (Long) -> Unit,
    title: String? = null,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
            )
        }
        entries.forEach { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "Open", role = Role.Button) { onOpen(entry.id) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(entry.displayName, style = MaterialTheme.typography.bodyLarge)
                // Without a site name the username is the display name, and would be there twice.
                if (entry.username != entry.displayName) {
                    Text(
                        text = entry.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReportPreview() {
    fun entry(id: Long, name: String) = CredentialSummary(id = id, siteName = name, username = "alice@example.com")
    VaultKeeperTheme(dynamicColor = false) {
        Report(
            report = AuditReport(
                checked = 24,
                reused = listOf(listOf(entry(1, "GitHub"), entry(2, "Netflix"), entry(3, "Forum"))),
                weak = listOf(entry(4, "Router")),
            ),
            onOpen = {},
            bottomPadding = 0.dp,
        )
    }
}
