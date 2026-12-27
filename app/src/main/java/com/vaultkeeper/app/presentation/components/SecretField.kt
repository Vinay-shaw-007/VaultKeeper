package com.vaultkeeper.app.presentation.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import com.vaultkeeper.app.R

// LEARN: The box for anything secret that is too long for the PIN pad. It tells the keyboard not to
// correct the text or learn it as a word, which a third-party keyboard can ignore. That is why the
// PIN has a pad of its own; a passphrase is long and arbitrary, and needs a real keyboard. It also
// refuses to copy or cut, so the only way a password gets onto the clipboard is the button that
// clears it again.
//
// While it shows dots it has to say dots as well. The library's field draws them and hands the real
// text to every accessibility service on the phone, which Android's own password box does not do. So
// what it says is replaced here, by a modifier that is applied after the field's own.
//
// The caller owns [state] and must keep it in `remember { TextFieldState() }`. The obvious
// rememberTextFieldState() saves the text with the screen, and Android writes that to disk.
@Composable
fun SecretField(
    state: TextFieldState,
    label: String,
    /** What the eye shows and hides, for a screen reader: "password", "passphrase". */
    noun: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    // Not saveable either: "the password is currently visible" is not worth writing to disk.
    var revealed by remember { mutableStateOf(false) }

    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        enabled = enabled,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        trailingIcon = {
            IconButton(onClick = { revealed = !revealed }) {
                Icon(
                    painter = painterResource(
                        if (revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                    ),
                    contentDescription = if (revealed) "Hide $noun" else "Show $noun",
                )
            }
        },
        modifier = modifier.fillMaxWidth().then(
            if (revealed) {
                Modifier
            } else {
                Modifier.semantics { editableText = AnnotatedString("•".repeat(state.text.length)) }
            },
        ),
    )
}
