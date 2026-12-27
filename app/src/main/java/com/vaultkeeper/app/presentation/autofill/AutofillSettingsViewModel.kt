package com.vaultkeeper.app.presentation.autofill

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vaultkeeper.app.autofill.AutofillSettings
import com.vaultkeeper.app.autofill.ChromeAutofill
import com.vaultkeeper.app.autofill.ChromeAutofillState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

// LEARN: Chrome's half of the answer is asked for every time the screen comes to the front, because
// the way to change it is to leave this screen, change it in Chrome, and come back.
@HiltViewModel
class AutofillSettingsViewModel @Inject constructor(
    private val settings: AutofillSettings,
    private val chromeAutofill: ChromeAutofill,
) : ViewModel() {

    private val _offerToSave = MutableStateFlow(settings.offerToSave)
    val offerToSave: StateFlow<Boolean> = _offerToSave.asStateFlow()

    /** Null until Chrome has answered. */
    private val _chrome = MutableStateFlow<ChromeAutofillState?>(null)
    val chrome: StateFlow<ChromeAutofillState?> = _chrome.asStateFlow()

    val chromeSettings: Intent get() = chromeAutofill.settingsIntent

    fun refresh() {
        viewModelScope.launch { _chrome.value = chromeAutofill.state() }
    }

    fun onOfferToSaveChange(offer: Boolean) {
        settings.offerToSave = offer
        _offerToSave.value = offer
    }
}
