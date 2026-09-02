package com.vaultkeeper.app.autofill

import android.app.PendingIntent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.VaultSession
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

// LEARN: The app's third entry point, after MainActivity and VaultKeeperApplication, and the first
// one another app can cause to run. Everything unusual about this file follows from that.
//
// **It refuses to fill VaultKeeper itself.** The vault's own credential form has a password box and
// its lock screen has a keypad, so without this check the service would offer the vault's contents
// into the vault, and -- worse -- into whatever a screenshotting attacker could get the form to
// show. There is no legitimate case for it, so it is refused before anything else happens.
//
// **A locked vault is answered with an authentication challenge, not with silence.** Returning no
// datasets would be easier and is wrong twice over: it tells the user the app has nothing saved
// for this site when it may have plenty, and it makes the feature look broken exactly when it is
// working. So the response carries an IntentSender instead, and the system shows a single "Unlock
// VaultKeeper" row; the datasets are built on the other side of a real unlock, by
// AutofillUnlockActivity. Nothing about the vault crosses into the response until then, which is
// the property that matters: autofill is not a second door into the vault, it is the same door.
//
// **Nothing is filled without a tap.** Every dataset is a row the user chooses. That is not a UX
// preference, it is the mitigation standing in for the app-to-domain verification this app cannot
// perform -- see AutofillMatching for why having no INTERNET permission rules that out.
@AndroidEntryPoint
class VaultAutofillService : AutofillService() {

    // LEARN: Lazy, and this is load-bearing rather than an optimisation. Resolving this use-case
    // pulls CredentialRepository, which pulls VaultDatabase, which DatabaseModule builds by calling
    // session.requirePassphrase() -- and that throws when the vault is locked, on purpose, because
    // "no unlock means no database" is enforced by construction here rather than by navigation.
    //
    // Hilt injects every field the moment this component is created, so a plain field turned that
    // deliberate guard into a process-killing crash: the system binds this service as soon as it is
    // the selected provider, onCreate threw IllegalStateException, and the whole app process died
    // -- so the *launcher icon* stopped working while the vault was locked, which is every cold
    // start. Lazy defers resolution to the first get(), which only happens after isUnlocked.
    @Inject
    lateinit var findAutofillCredentials: Lazy<FindAutofillCredentialsUseCase>

    @Inject
    lateinit var session: VaultSession

    @Inject
    lateinit var pinManager: PinManager

    private val parser = AutofillStructureParser()

    // A scope of the service's own, because a fill request outlives no lifecycle this class has:
    // the framework hands over a callback and expects it later. SupervisorJob so one failed request
    // cannot take the scope down with it and silently kill every request after it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        val form = parser.parse(request.fillContexts.map { it.structure })

        // No fields worth filling, or a request this app must not answer. onSuccess(null) is the
        // documented way to say "nothing from me" -- onFailure would put an error in the user's
        // face for the entirely normal case of a form with no login on it.
        // isPinSet is also checked, and not only as an optimisation: with no vault there is nothing
        // to unlock, so the challenge below would send the user to a lock screen for a vault that
        // does not exist. A fresh install that has never been opened stays silent.
        if (form == null || form.target.packageName == packageName || !pinManager.isPinSet()) {
            callback.onSuccess(null)
            return
        }

        if (!session.isUnlocked) {
            callback.onSuccess(unlockChallenge(form))
            return
        }

        val job = scope.launch {
            callback.onSuccess(respond(form))
        }
        // The framework cancels when the user dismisses the form or types on. Without this the
        // vault would keep being decrypted for a request whose answer nobody will read.
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    /**
     * Matched credentials, or the whole vault clearly labelled as unmatched.
     *
     * The fallback is the difference between autofill working everywhere and working only where a
     * package name happens to reveal its brand. See FindAutofillCredentialsUseCase.all for the
     * apps that miss; AutofillResponseBuilder attaches the header that keeps this honest.
     */
    private suspend fun respond(form: ParsedForm): FillResponse? = runCatching {
        val matched = findAutofillCredentials.get()(form.target)
        if (matched.isNotEmpty()) {
            AutofillResponseBuilder.datasets(this, form, matched)
        } else {
            AutofillResponseBuilder.datasets(this, form, findAutofillCredentials.get().all(), unmatched = true)
        }
    }.getOrNull()

    /**
     * A response holding no vault data at all: one row that launches the unlock screen.
     *
     * The PendingIntent is mutable because the framework writes the session's own extras into it
     * before sending, which is how AutofillUnlockActivity learns to reply with
     * EXTRA_AUTHENTICATION_RESULT. FLAG_CANCEL_CURRENT rather than FLAG_UPDATE_CURRENT so a stale
     * intent from an earlier form can never be reused against a later one.
     */
    private fun unlockChallenge(form: ParsedForm): FillResponse {
        val intent = AutofillUnlockActivity.intent(this, form)
        val pending = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        return FillResponse.Builder()
            .also {
                AutofillPresentations.requireUnlock(
                    context = this,
                    builder = it,
                    ids = form.autofillIds(),
                    sender = pending.intentSender,
                    label = "Unlock vault",
                )
            }
            .build()
    }

    /**
     * onSaveRequest is required by the base class and deliberately declines every request.
     *
     * The response this service builds carries no SaveInfo, so the framework never offers to save
     * and this is only reachable if that changes. Failing loudly rather than pretending to succeed
     * is the safer half-built state: a silent onSuccess() would tell the user their new password
     * had been stored when nothing was written. See CLAUDE.md for what saving still needs.
     */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onFailure("Saving from autofill is not available yet.")
    }
}
