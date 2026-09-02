package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import android.view.autofill.AutofillManager

// LEARN: The three questions the UI needs to ask about autofill, and nothing else.
//
// Deliberately a plain object taking a Context rather than an injected class, which is a departure
// from how SecureClipboard and the rest of the security layer are wired. The reason those are
// injected is that they hold state or wrap something a JVM test needs to fake; this holds neither.
// Every answer here comes straight from a system service, there is no behaviour to substitute, and
// the only caller is a composable that already has a Context. An interface and a Hilt binding would
// be ceremony around three one-line delegations.
//
// Note what is absent: there is no way for the app to turn autofill on. Android requires the user
// to choose the service in Settings, and [enableIntent] only asks. An app that could enable itself
// as the system's autofill provider would be a much worse thing than one that cannot.
object AutofillSetup {

    /**
     * Whether this device has autofill at all.
     *
     * False on a device whose maker stripped the service, which does happen, and on some work
     * profiles. The menu entry is hidden rather than disabled in that case: an entry that can never
     * do anything is worse than no entry, because it reads as a bug in this app.
     */
    fun isSupported(context: Context): Boolean =
        context.getSystemService(AutofillManager::class.java)?.isAutofillSupported == true

    /** Whether VaultKeeper specifically is the chosen provider. */
    fun isEnabled(context: Context): Boolean =
        context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true

    /**
     * The system prompt asking to make VaultKeeper the provider.
     *
     * The package URI is required: without it the intent opens the generic autofill settings list
     * and the user has to find this app themselves, which is a different and worse flow than the
     * one-tap confirmation this produces.
     */
    fun enableIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
            .setData("package:${context.packageName}".toUri())
}
