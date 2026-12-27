package com.vaultkeeper.app.autofill

import android.content.Context
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import com.vaultkeeper.app.domain.model.Credential

// LEARN: The two things this app ever says to an app that is being filled: "I am here", and then the
// one login the user chose for it.
//
// Nothing else, because whatever is said is delivered to that app's own process on its way to the
// screen. The dropdown used to list the matching logins, so any app with a login form could read
// the names of the accounts the user has for it. When nothing matched it listed everything, which
// was every site and username in the vault. Choosing happens inside VaultKeeper now, so there is
// nothing in the first answer to read.
internal object AutofillResponseBuilder {

    /**
     * One row that opens VaultKeeper, and holds nothing from the vault.
     *
     * Keep [label] short: the row is as wide as the field it hangs from, and about fourteen
     * characters survive on a narrow one. The badge beside it carries the name.
     *
     * With [offerToSave], Android will also ask whether to save whatever is typed into the form.
     */
    fun offer(context: Context, form: ParsedForm, label: String, offerToSave: Boolean): FillResponse =
        FillResponse.Builder()
            .apply { if (offerToSave) saveInfo(form)?.let(::setSaveInfo) }
            .addDataset(
                AutofillPresentations.dataset(
                    context = context,
                    form = form,
                    label = label,
                    username = null,
                    password = null,
                    unlock = AutofillUnlockActivity.sender(context, form),
                ),
            )
            .build()

    /**
     * What to watch, so that Android knows when there is a login to offer to save.
     *
     * Android compares each box with what autofill put in it and asks only if something else was
     * typed, so filling a login from the vault does not lead to an offer to save it again.
     *
     * With no password box this is the first half of a login that asks for the username on a screen
     * of its own. That is worth nothing yet, so the flag says to keep it and not to ask until the
     * other half has been seen.
     *
     * Many apps are a single activity whose screens come and go inside it, and never tell Android
     * that a form was sent. For those the sign is that the boxes have gone from the screen.
     */
    private fun saveInfo(form: ParsedForm): SaveInfo? {
        val password = form.passwordId
        if (password == null) {
            val username = form.usernameId ?: return null
            return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME, arrayOf(username))
                .setFlags(SaveInfo.FLAG_DELAY_SAVE)
                .build()
        }

        val alsoWatch: List<AutofillId> = listOfNotNull(form.usernameId) + form.otherPasswordIds
        return SaveInfo.Builder(
            SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD,
            arrayOf(password),
        )
            .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            .setDescription("You can check it before it goes into your vault.")
            .apply { if (alsoWatch.isNotEmpty()) setOptionalIds(alsoWatch.toTypedArray()) }
            .build()
    }

    /**
     * The answer once the user has picked [credential].
     *
     * Labelled with the username, which that app is about to be given anyway, and not with the name
     * the user filed the entry under, which is none of its business.
     */
    fun filled(context: Context, form: ParsedForm, credential: Credential): Dataset =
        AutofillPresentations.dataset(
            context = context,
            form = form,
            label = credential.username,
            username = credential.username,
            password = credential.password,
        )
}
