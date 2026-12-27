package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillResponse
import android.service.autofill.Presentations
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.vaultkeeper.app.R

// LEARN: Every API-level branch in the autofill feature, collected in one file so the rest of it
// reads as though the split does not exist.
//
// The split is not optional and not cosmetic. Android 13 (API 33) replaced the way a dataset
// carries its on-screen presentation: Dataset.Builder.setValue(id, value, RemoteViews) and
// FillResponse.Builder.setAuthentication(ids, sender, RemoteViews) were both deprecated in favour
// of a Field/Presentations pair. The replacements are themselves API 33, and this app is minSdk 29,
// so the deprecated calls are still the only ones that exist on Android 10, 11 and 12 -- a third
// of the supported range. Writing only the new API would not compile against minSdk; writing only
// the old one would put a deprecation warning in a build that treats warnings as regressions.
//
// So both are written, the @Suppress is scoped to the two legacy calls that need it rather than to
// a file or a class, and every other file in this package stays free of Build.VERSION checks.
internal object AutofillPresentations {

    /** One row in the system's dropdown: the site, then the username, never the password. */
    fun row(context: Context, label: String): RemoteViews =
        RemoteViews(context.packageName, R.layout.autofill_dataset).apply {
            setTextViewText(R.id.autofill_dataset_label, label)
        }

    /**
     * One row for [form], covering whichever of its fields exist.
     *
     * Both fields are optional because forms are: a site that asks for the password on a second
     * screen produces a request with only a password field, and one that has already remembered
     * the user produces the same. Filling only what is there is correct; a dataset with no fields
     * at all is never built, because the caller checks the form is fillable first.
     *
     * With an [unlock] sender this is an offer: [password] is null, and tapping the row sends the
     * framework to that activity for a dataset that has it. Without one it is the answer. The
     * username is present in both because the framework matches it against what the user has
     * typed so far, and a row that has no value to match vanishes at the first keystroke.
     */
    fun dataset(
        context: Context,
        form: ParsedForm,
        label: String,
        username: String,
        password: String?,
        unlock: IntentSender? = null,
    ): Dataset {
        val builder = Dataset.Builder().setAuthentication(unlock)
        val usernameValue = AutofillValue.forText(username)
        // A null value is how the platform spells "this field belongs to the dataset, and you will
        // get its value after authenticating".
        val passwordValue = password?.let(AutofillValue::forText)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(row(context, label))
                .build()
            form.usernameId?.let { builder.setField(it, field(usernameValue, presentations)) }
            form.passwordId?.let { builder.setField(it, field(passwordValue, presentations)) }
        } else {
            // A fresh RemoteViews per field: the framework parcels each one, and sharing a single
            // instance across fields is not part of the contract this API documents.
            @Suppress("DEPRECATION")
            form.usernameId?.let { builder.setValue(it, usernameValue, row(context, label)) }
            @Suppress("DEPRECATION")
            form.passwordId?.let { builder.setValue(it, passwordValue, row(context, label)) }
        }
        return builder.build()
    }

    /**
     * Makes [builder] demand an unlock before any value is produced.
     *
     * The framework shows [label] as a single row. Keep it short: the fill UI sizes itself to the
     * anchored field and truncates, and roughly fourteen characters survive on a narrow one, so
     * "Unlock VaultKeeper" arrived on device as "Unlock VaultKe...". The badge carries the brand.
     * Tapping it launches [sender] and waits for that activity to hand back a response. Nothing
     * about the vault crosses into this one, which is the point -- see VaultAutofillService for why
     * the locked case cannot simply be an empty answer.
     */
    fun requireUnlock(
        context: Context,
        builder: FillResponse.Builder,
        ids: Array<AutofillId>,
        sender: IntentSender,
        label: String,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val presentations = Presentations.Builder()
                .setMenuPresentation(row(context, label))
                .build()
            builder.setAuthentication(ids, sender, presentations)
        } else {
            @Suppress("DEPRECATION")
            builder.setAuthentication(ids, sender, row(context, label))
        }
    }

    // Annotated rather than guarded: the signature names two API 33 types, so lint cannot infer
    // the version from the SDK_INT check at the call site.
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun field(value: AutofillValue?, presentations: Presentations): Field =
        Field.Builder()
            .apply { value?.let(::setValue) }
            .setPresentations(presentations)
            .build()
}
