package com.vaultkeeper.app.autofill

import android.content.Context
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.widget.RemoteViews
import com.vaultkeeper.app.R
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialInfo
import com.vaultkeeper.app.domain.model.CredentialSummary

// LEARN: Turning matched credentials into a FillResponse, in one place because there are two
// callers that must not drift: VaultAutofillService answers directly when the vault is already
// open, and AutofillUnlockActivity answers on the far side of an unlock. A user who filled from a
// warm app and one who filled after typing their PIN must see the same rows, or the difference
// reads as a bug in whichever they hit second.
//
// LEARN: The rows it builds contain no passwords, and that closes a leak rather than saving work.
// An authentication result travels *through the app being filled*: the framework launches
// AutofillUnlockActivity on that app's behalf, so what the activity replies with is delivered to
// that app's own process on its way to the system. While each row carried its password, unlocking
// from a login form handed the app behind it every password in the list -- and when nothing
// matched, the list is the whole vault. Now each row asks to be unlocked individually, and the one
// credential that crosses is the one the user tapped, bound for that app anyway.
internal object AutofillResponseBuilder {

    /**
     * One row per credential, or null when there are none.
     *
     * Null rather than an empty response: an empty FillResponse still puts this service's name in
     * front of the user with nothing under it, while null tells the framework there is nothing
     * here and lets another service, or the keyboard's own suggestions, have the space.
     */
    fun datasets(
        context: Context,
        form: ParsedForm,
        matches: List<CredentialSummary>,
        unmatched: Boolean = false,
    ): FillResponse? {
        if (matches.isEmpty()) return null

        val builder = FillResponse.Builder()
        // The header is the whole reason offering everything is acceptable rather than reckless.
        // Matching an app is a heuristic that misses a predictable class of them, so a vault that
        // refuses to show anything is useless for exactly the apps people most want filled -- but
        // a list presented *as if it matched* would teach the user that VaultKeeper vouches for
        // the app, which it cannot. Saying so turns the same list into an informed choice.
        if (unmatched) {
            builder.setHeader(RemoteViews(context.packageName, R.layout.autofill_header))
        }
        matches.forEach { credential ->
            builder.addDataset(
                AutofillPresentations.dataset(
                    context = context,
                    form = form,
                    label = label(credential),
                    username = credential.username,
                    password = null,
                    unlock = AutofillUnlockActivity.sender(context, form, credential.id),
                ),
            )
        }
        return builder.build()
    }

    /** The answer to a tap on one row: that credential, with its password. */
    fun filled(context: Context, form: ParsedForm, credential: Credential): Dataset =
        AutofillPresentations.dataset(
            context = context,
            form = form,
            label = label(credential),
            username = credential.username,
            password = credential.password,
        )

    /**
     * The row's text: the site, then the username.
     *
     * Both, rather than just the site, because the case that most needs telling apart is two
     * accounts on one site -- which is the same case grouping exists for, and the reason the
     * duplicate checker treats it as legitimate rather than as a mistake. A row saying only
     * "GitHub" twice would be unusable at exactly that moment.
     */
    private fun label(credential: CredentialInfo): String {
        val site = credential.displayName.trim()
        val user = credential.username.trim()
        return when {
            site.isEmpty() -> user
            user.isEmpty() -> site
            else -> "$site — $user"
        }
    }
}
