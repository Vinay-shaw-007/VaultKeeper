package com.vaultkeeper.app.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import com.vaultkeeper.app.security.AutoLock
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.security.VaultSession
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

// LEARN: The app's third entry point, after MainActivity and VaultKeeperApplication, and the first
// one another app can cause to run. Everything unusual about this file follows from that.
//
// **It refuses to fill VaultKeeper itself.** The vault's own credential form has a password box and
// its lock screen has a keypad, so without this check the service would offer the vault's contents
// into the vault, and -- worse -- into whatever a screenshotting attacker could get the form to
// show. There is no legitimate case for it, so it is refused before anything else happens.
//
// **It answers every other form with the same single row**, whether or not anything is saved for that
// app and whether the vault is open or locked. Which logins there are is decided and shown inside
// VaultKeeper, after the row is tapped, by AutofillUnlockActivity. So this class never reads the
// vault, and there is nothing in its answer for the asking app to learn from. See
// AutofillResponseBuilder for what used to be in it.
//
// **Saving works the same way round.** Android asks the user in its own words, and only a yes brings
// the login here. It is not stored from here either: it goes to AutofillSaveActivity, which unlocks
// the vault and shows it to be checked first.
//
// **Nothing is filled without a tap.** Every login is a row the user chooses. That is not a UX
// preference, it is the mitigation standing in for the app-to-domain verification this app cannot
// perform -- see AutofillMatching for why having no INTERNET permission rules that out.
@AndroidEntryPoint
class VaultAutofillService : AutofillService() {

    @Inject
    lateinit var session: VaultSession

    @Inject
    lateinit var pinManager: PinManager

    @Inject
    lateinit var autoLock: AutoLock

    @Inject
    lateinit var settings: AutofillSettings

    @Inject
    lateinit var pendingLogins: PendingLogins

    private val parser = AutofillStructureParser()

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        // This process may have been frozen since the app was last on screen, in which case the lock
        // timer has not run and the vault only looks open.
        autoLock.lockIfExpired()

        val form = parser.parse(request.fillContexts.map { it.structure })

        // No fields worth filling, or a request this app must not answer. onSuccess(null) is the
        // documented way to say "nothing from me" -- onFailure would put an error in the user's
        // face for the entirely normal case of a form with no login on it.
        // isPinSet is also checked: with no vault there is nothing to unlock, so the row would send the
        // user to a lock screen for a vault that does not exist. A fresh install that has never been
        // opened stays silent.
        if (form == null || form.packageName == packageName || !pinManager.isPinSet()) {
            callback.onSuccess(null)
            return
        }

        val label = if (session.isUnlocked) "Choose a login" else "Unlock vault"
        callback.onSuccess(AutofillResponseBuilder.offer(this, form, label, settings.offerToSave))
    }

    /** The user has said yes to Android's own "Save to VaultKeeper?". */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val form = parser.parseFilled(request.fillContexts.map { it.structure })
        if (form == null || form.packageName == packageName || !pinManager.isPinSet()) {
            // Written to the system log and shown to nobody, so it must not say what was typed.
            callback.onFailure("There was no login to save.")
            return
        }
        val token = pendingLogins.hold(form)
        // Immutable, unlike the one for filling: nobody has anything to add to it.
        val sender = PendingIntent.getActivity(
            this, 0, AutofillSaveActivity.intent(this, token), PendingIntent.FLAG_IMMUTABLE,
        ).intentSender
        callback.onSuccess(sender)
        openIfNobodyDoes(token)
    }

    /**
     * Opens the screen from here if a second later it has not been.
     *
     * Android passes the sender to the login screen of the other app to be launched from there. A
     * login screen closes as soon as it has done its job, and once it has been cleared from memory
     * the request goes nowhere, without an error: the user has tapped Save and nothing happens. It
     * takes no more than thinking about the question for ten seconds.
     *
     * A service bound for autofill is allowed to open a screen from the background.
     */
    private fun openIfNobodyDoes(token: String) {
        Handler(Looper.getMainLooper()).postDelayed({
            if (pendingLogins.isHeld(token) && !AutofillSaveActivity.isStarted(this, token)) {
                startActivity(
                    AutofillSaveActivity.intent(this, token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }, LAUNCH_GRACE_MILLIS)
    }

    private companion object {
        const val LAUNCH_GRACE_MILLIS = 1_000L
    }
}
