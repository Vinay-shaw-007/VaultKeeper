package com.vaultkeeper.app.autofill

import android.os.CancellationSignal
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
        callback.onSuccess(AutofillResponseBuilder.offer(this, form, label))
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
