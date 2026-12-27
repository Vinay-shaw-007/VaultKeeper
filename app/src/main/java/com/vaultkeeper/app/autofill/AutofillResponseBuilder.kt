package com.vaultkeeper.app.autofill

import android.content.Context
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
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
     */
    fun offer(context: Context, form: ParsedForm, label: String): FillResponse =
        FillResponse.Builder()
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
