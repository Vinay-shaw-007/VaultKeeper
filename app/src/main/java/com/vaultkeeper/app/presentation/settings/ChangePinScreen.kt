package com.vaultkeeper.app.presentation.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.presentation.lock.CurrentPinEntry
import com.vaultkeeper.app.presentation.lock.NewPinEntry
import com.vaultkeeper.app.security.PinManager

// LEARN: The lock screen and the create-a-PIN screen, one after the other, and made of the same two
// pieces so that a PIN is typed, counted and refused here exactly as it is there.
//
// It has a Cancel button and no app bar. A keypad needs nearly all the height a phone on its side
// has, and a bar would push the bottom row off it.
//
// There is no cancelling the half second in which the new PIN is being stored. Leaving then would
// not stop it, and somebody who thinks they cancelled would find their old PIN refused.
@Composable
fun ChangePinScreen(
    onChanged: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChangePinViewModel = hiltViewModel(),
) {
    val step by viewModel.step.collectAsStateWithLifecycle()

    LaunchedEffect(step) { if (step == ChangePinStep.Changed) onChanged() }

    when (val current = step) {
        ChangePinStep.CurrentPin -> CurrentPinEntry(
            title = "Change your PIN",
            subtitle = "Enter your current PIN first",
            gate = viewModel.gate,
            onSubmit = viewModel::submitCurrentPin,
            onUseBiometric = viewModel::useBiometric,
            modifier = modifier,
            footer = { CancelButton(onCancel) },
        )

        is ChangePinStep.NewPin -> {
            BackHandler(enabled = current.saving) {}
            NewPinEntry(
                title = "Choose a new PIN",
                subtitle = "At least ${PinManager.MIN_PIN_LENGTH} digits",
                savingText = "Changing your PIN…",
                saving = current.saving,
                failure = current.failure,
                onSave = viewModel::saveNewPin,
                modifier = modifier,
                footer = { CancelButton(onCancel, enabled = !current.saving) },
            )
        }

        // On its way out. Nothing to show, and nothing left to press.
        ChangePinStep.Changed -> Unit
    }
}

@Composable
private fun CancelButton(onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.padding(top = 8.dp)) {
        Text("Cancel")
    }
}
