package com.vaultkeeper.app.presentation.credential.form

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.password.CharacterKind
import com.vaultkeeper.app.domain.password.PasswordRecipe
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import kotlin.math.roundToInt

// LEARN: A dialog with a password already in it, not a page of settings. Most people want the next
// password and nothing else, so that is two taps, and the choices are there for the site that says
// "no special characters". They are remembered, so for somebody who always meets the same rule they
// are choices once.
//
// Nothing reaches the form until Use is tapped. The button used to write straight into the password
// box, and on the edit screen that box holds a password somebody may still need.
@Composable
fun GeneratorDialog(
    initialRecipe: PasswordRecipe,
    generate: (PasswordRecipe) -> String,
    onUse: (password: String, recipe: PasswordRecipe) -> Unit,
    onDismiss: () -> Unit,
) {
    var recipe by remember { mutableStateOf(initialRecipe) }
    // In `remember` and not saveable, like every password here.
    var password by remember { mutableStateOf(generate(initialRecipe)) }

    fun change(to: PasswordRecipe) {
        if (to == recipe) return
        recipe = to
        password = generate(to)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generate password") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = password,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { password = generate(recipe) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "Make another",
                        )
                    }
                }
                if (recipe.entropyBits < WEAK_BELOW_BITS) {
                    Text(
                        text = "Easy to guess. Make it longer if the site lets you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                LengthRow(recipe.length) { change(recipe.copy(length = it)) }

                CharacterKind.entries.forEach { kind ->
                    val on = kind in recipe.kinds
                    SwitchRow(
                        label = kind.label,
                        checked = on,
                        // The last one stays on, because a password has to be made of something.
                        enabled = !on || recipe.kinds.size > 1,
                        onCheckedChange = {
                            change(recipe.copy(kinds = if (it) recipe.kinds + kind else recipe.kinds - kind))
                        },
                    )
                }
                SwitchRow(
                    label = "Leave out look-alikes, such as 0 and O",
                    checked = recipe.avoidLookAlikes,
                    onCheckedChange = { change(recipe.copy(avoidLookAlikes = it)) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onUse(password, recipe) }) { Text("Use password") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LengthRow(length: Int, onLengthChange: (Int) -> Unit) {
    val range = PasswordRecipe.LENGTHS
    val slider = remember {
        SliderState(length.toFloat(), trackRange = range.first.toFloat()..range.last.toFloat())
    }
    // The buttons on either side move it too.
    slider.value = length.toFloat()

    Column(modifier = Modifier.padding(top = 12.dp)) {
        Text("$length characters", color = MaterialTheme.colorScheme.onSurface)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // A slider this wide moves several characters at a touch, and "exactly 12" is what sites
            // ask for.
            TextButton(
                onClick = { onLengthChange(length - 1) },
                enabled = length > range.first,
                modifier = Modifier.semantics { contentDescription = "One shorter" },
            ) { Text("−") }
            Slider(
                state = slider,
                onValueChange = { onLengthChange(it.roundToInt()) },
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "Length"
                        stateDescription = "$length characters"
                    },
            )
            TextButton(
                onClick = { onLengthChange(length + 1) },
                enabled = length < range.last,
                modifier = Modifier.semantics { contentDescription = "One longer" },
            ) { Text("+") }
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 16.dp),
        )
        // Null, so that the row is one thing to tap and one thing to announce.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

private val CharacterKind.label: String
    get() = when (this) {
        CharacterKind.UPPERCASE -> "Capital letters"
        CharacterKind.LOWERCASE -> "Small letters"
        CharacterKind.DIGITS -> "Digits"
        CharacterKind.SYMBOLS -> "Symbols"
    }

/**
 * About ten characters of any kind. Below that somebody with a stolen list of scrambled passwords
 * and a few graphics cards gets there.
 */
private const val WEAK_BELOW_BITS = 64

@Preview
@Composable
private fun GeneratorDialogPreview() {
    VaultKeeperTheme {
        GeneratorDialog(
            initialRecipe = PasswordRecipe(),
            generate = { "aB3\$kL9!mN2@pQ7&" },
            onUse = { _, _ -> },
            onDismiss = {},
        )
    }
}
