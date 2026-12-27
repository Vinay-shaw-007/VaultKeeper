package com.vaultkeeper.app.presentation.autofill

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.presentation.components.Notice

/** Which app or website a password is about to go to, or has just come from, in words. */
data class Destination(val name: String, val detail: String?, val warning: String?) {
    companion object {
        fun of(target: AutofillTarget, appName: String?): Destination {
            val app = appName ?: target.packageName
            return when {
                target.webDomain != null -> Destination(target.webDomain, "in $app", warning = null)
                target.unverifiedDomain != null -> Destination(
                    name = app,
                    detail = target.packageName.takeIf { it != app },
                    warning = "This app says it is showing ${target.unverifiedDomain}. VaultKeeper " +
                        "can't check that, because it doesn't recognise the app as a web browser.",
                )
                else -> Destination(app, target.packageName.takeIf { it != app }, warning = null)
            }
        }
    }
}

/** [lead] is the line above the name, such as "Signing in to". */
@Composable
fun DestinationHeader(lead: String, destination: Destination, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Column(modifier = Modifier.padding(bottom = 8.dp).semantics(mergeDescendants = true) { }) {
            Text(
                text = lead,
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
        destination.warning?.let { Notice(it) }
    }
}
