package com.vaultkeeper.app.autofill

import android.content.Context
import androidx.core.content.edit

/** What the user has chosen about autofill, beyond switching it on in Android's settings. */
interface AutofillSettings {
    /** Whether Android should ask to save a login typed into another app. */
    var offerToSave: Boolean
}

// LEARN: On unless switched off, because the question comes from Android at the moment it is useful
// and one tap answers it. It can be switched off because the same question about every form in every
// app is also the most common reason people turn a password manager's autofill off altogether.
class SharedPreferencesAutofillSettings(private val context: Context) : AutofillSettings {

    private val preferences
        get() = context.getSharedPreferences("autofill_settings", Context.MODE_PRIVATE)

    override var offerToSave: Boolean
        get() = preferences.getBoolean(KEY_OFFER_TO_SAVE, true)
        set(value) = preferences.edit { putBoolean(KEY_OFFER_TO_SAVE, value) }

    private companion object {
        const val KEY_OFFER_TO_SAVE = "offer_to_save"
    }
}
