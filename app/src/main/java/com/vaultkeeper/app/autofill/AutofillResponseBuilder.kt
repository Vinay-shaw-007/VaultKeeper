package com.vaultkeeper.app.autofill

import android.content.Context
import android.service.autofill.FillResponse
import com.vaultkeeper.app.domain.model.Credential

// LEARN: Turning matched credentials into a FillResponse, in one place because there are two
// callers that must not drift: VaultAutofillService answers directly when the vault is already
// open, and AutofillUnlockActivity answers on the far side of an unlock. A user who filled from a
// warm app and one who filled after typing their PIN must see the same rows, or the difference
// reads as a bug in whichever they hit second.
internal object AutofillResponseBuilder {

    /**
     * One dataset per credential, or null when there are none.
     *
     * Null rather than an empty response: an empty FillResponse still puts this service's name in
     * front of the user with nothing under it, while null tells the framework there is nothing
     * here and lets another service, or the keyboard's own suggestions, have the space.
     */
    fun datasets(context: Context, form: ParsedForm, matches: List<Credential>): FillResponse? {
        if (matches.isEmpty()) return null

        val builder = FillResponse.Builder()
        matches.forEach { credential ->
            builder.addDataset(
                AutofillPresentations.dataset(
                    context = context,
                    form = form,
                    label = label(credential),
                    username = credential.username,
                    password = credential.password,
                ),
            )
        }
        return builder.build()
    }

    /**
     * The row's text: the site, then the username.
     *
     * Both, rather than just the site, because the case that most needs telling apart is two
     * accounts on one site -- which is the same case grouping exists for, and the reason the
     * duplicate checker treats it as legitimate rather than as a mistake. A row saying only
     * "GitHub" twice would be unusable at exactly that moment.
     */
    private fun label(credential: Credential): String {
        val site = credential.displayName.trim()
        val user = credential.username.trim()
        return when {
            site.isEmpty() -> user
            user.isEmpty() -> site
            else -> "$site — $user"
        }
    }
}
