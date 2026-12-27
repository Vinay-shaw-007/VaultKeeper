package com.vaultkeeper.app.presentation.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.security.PinManager

// LEARN: First-run PIN creation, separate from LockScreen because the two have opposite trust
// assumptions: this one runs before a PIN exists and must create one, while LockScreen runs against
// an existing PIN and must never create one. Merging them risks a bug where a failed unlock quietly
// re-initialises the credential -- which is indistinguishable from an attacker setting their own.
// ChangePinScreen is the one that may do both, and it does them in that order.
//
// There is no "done" callback. Creating the vault also opens it, so the vault screens replace this
// one; asking for the PIN a third time, seconds after it was typed twice, proved nothing.
@Composable
fun SetPinScreen(
    modifier: Modifier = Modifier,
    viewModel: SetPinViewModel = hiltViewModel(),
) {
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val failure by viewModel.failure.collectAsStateWithLifecycle()

    NewPinEntry(
        title = "Create a PIN",
        subtitle = "At least ${PinManager.MIN_PIN_LENGTH} digits. It unlocks the vault if " +
            "biometrics are unavailable.",
        savingText = "Creating your vault…",
        saving = saving,
        failure = failure,
        onSave = viewModel::savePin,
        modifier = modifier,
    )
}
