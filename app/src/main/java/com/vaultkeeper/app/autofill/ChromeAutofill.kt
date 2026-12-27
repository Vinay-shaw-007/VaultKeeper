package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Whether Chrome lets this app fill in web pages. */
enum class ChromeAutofillState {
    NOT_INSTALLED,

    /** Chrome learned to work with other password managers in version 135. */
    TOO_OLD,
    OFF,
    ON,
}

// LEARN: Chrome has a switch of its own for this, and it is off to begin with. Being chosen in
// Android's settings is enough for every other app and does nothing at all in Chrome: no row, no
// error, and no way for the user to tell why. So this app has to be the one that says it.
//
// The switch can be read but not set. Chrome publishes it through a content provider and accepts a
// request to open its settings, both documented at
// https://developer.android.com/identity/autofill/autofill-services
//
// An interface so that the ViewModel can be tested, since neither half exists on a JVM.
interface ChromeAutofill {
    /** Asks Chrome, which is another process and may have to be started first. */
    suspend fun state(): ChromeAutofillState

    /** Opens Chrome's settings. */
    val settingsIntent: Intent
}

class InstalledChromeAutofill(
    private val context: Context,
    private val dispatcher: CoroutineDispatcher,
) : ChromeAutofill {

    override suspend fun state(): ChromeAutofillState = withContext(dispatcher) { read() }

    private fun read(): ChromeAutofillState {
        try {
            if (!context.packageManager.getApplicationInfo(PACKAGE, 0).enabled) {
                return ChromeAutofillState.NOT_INSTALLED
            }
        } catch (_: PackageManager.NameNotFoundException) {
            return ChromeAutofillState.NOT_INSTALLED
        }

        // Null when there is no such provider, which is how an older Chrome answers.
        val cursor = context.contentResolver
            .query(STATE_URI.toUri(), arrayOf(STATE_COLUMN), null, null, null)
            ?: return ChromeAutofillState.TOO_OLD
        return cursor.use {
            val column = it.getColumnIndex(STATE_COLUMN)
            when {
                column < 0 || !it.moveToFirst() -> ChromeAutofillState.TOO_OLD
                it.getInt(column) == 0 -> ChromeAutofillState.OFF
                else -> ChromeAutofillState.ON
            }
        }
    }

    override val settingsIntent: Intent
        get() = Intent(Intent.ACTION_APPLICATION_PREFERENCES)
            .addCategory(Intent.CATEGORY_DEFAULT)
            .addCategory(Intent.CATEGORY_APP_BROWSER)
            .addCategory(Intent.CATEGORY_PREFERENCE)
            .setPackage(PACKAGE)

    private companion object {
        const val PACKAGE = "com.android.chrome"
        const val STATE_URI =
            "content://$PACKAGE.AutofillThirdPartyModeContentProvider/autofill_third_party_mode"
        const val STATE_COLUMN = "autofill_third_party_state"
    }
}
