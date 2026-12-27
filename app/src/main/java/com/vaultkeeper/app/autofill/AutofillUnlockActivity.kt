package com.vaultkeeper.app.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.domain.usecase.RevealCredentialUseCase
import com.vaultkeeper.app.presentation.lock.LockScreen
import com.vaultkeeper.app.security.AutoLock
import com.vaultkeeper.app.security.VaultSession
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

// LEARN: What stands between another app's login form and this vault. It is launched by a tap on a
// row in the autofill dropdown, and does one of two things:
//
//   "Unlock vault"        shows LockScreen, then replies with the rows for that form.
//   one credential's row  replies with that credential, password included.
//
// The second usually shows nothing at all: the vault is open, so it answers and finishes, which is
// why its theme is translucent. If the vault locked itself between the dropdown appearing and the
// tap, LockScreen comes first there too.
//
// It reuses LockScreen itself rather than a lookalike, which is the whole point of the screen being
// a plain composable taking a callback. The PIN keypad, the persisted five-strike lockout, the
// biometric prompt and the self-healing enrolment are the same code paths the app's own lock uses,
// so there is no second implementation to keep in step and no cheaper unlock reachable from here.
//
// FragmentActivity for the same reason MainActivity is one: androidx.biometric's public
// BiometricPrompt constructors all take one, and LockScreen looks for exactly that through
// LocalActivity.
@AndroidEntryPoint
class AutofillUnlockActivity : FragmentActivity() {

    @Inject
    lateinit var findAutofillCredentials: FindAutofillCredentialsUseCase

    @Inject
    lateinit var revealCredential: RevealCredentialUseCase

    @Inject
    lateinit var session: VaultSession

    @Inject
    lateinit var autoLock: AutoLock

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The same reasoning as MainActivity: this draws a keypad over another app's login form,
        // and the recents thumbnail is the leak that actually happens.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        val form = intent.parsedForm()
        if (form == null) {
            // Launched with nothing to fill. Cancelling rather than showing a keypad matters:
            // an unlock the user cannot connect to anything they did is the shape of a phishing
            // prompt, and this activity is reachable through a PendingIntent held by the system.
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        // Asked here because the check in onActivityStarted comes after this method, and an
        // unlocked vault is about to be answered from without showing anything.
        autoLock.lockIfExpired()
        if (session.isUnlocked) {
            reply(form)
            return
        }

        enableEdgeToEdge()
        setContent {
            VaultKeeperTheme {
                // Surface, because the window behind this activity is transparent.
                Surface(modifier = Modifier.fillMaxSize()) {
                    LockScreen(onAuthenticated = { reply(form) })
                }
            }
        }
    }

    private fun reply(form: ParsedForm) {
        val credentialId = intent.getLongExtra(EXTRA_CREDENTIAL_ID, Credential.NO_ID)
        lifecycleScope.launch {
            if (credentialId == Credential.NO_ID) replyWithRows(form) else replyWith(credentialId, form)
            finish()
        }
    }

    /**
     * Hands the framework the rows that could not be built before the unlock.
     *
     * EXTRA_AUTHENTICATION_RESULT is the documented channel: the framework treats the returned
     * FillResponse as though the service had produced it originally, so the user sees the rows
     * appear on the form they were already looking at rather than being sent back to it.
     *
     * A null response is still RESULT_OK. The unlock succeeded and the honest answer is "nothing
     * saved for this app" -- reporting cancellation instead would make a correct empty vault look
     * like a failed PIN.
     */
    private suspend fun replyWithRows(form: ParsedForm) {
        val response = runCatching {
            val matched = findAutofillCredentials(form.target)
            if (matched.isNotEmpty()) {
                AutofillResponseBuilder.datasets(this, form, matched)
            } else {
                // Same fallback as the unlocked path in VaultAutofillService, so a user who
                // had to unlock sees exactly what a user with a warm app sees.
                AutofillResponseBuilder.datasets(
                    this,
                    form,
                    findAutofillCredentials.all(),
                    unmatched = true,
                )
            }
        }.getOrNull()
        setResult(RESULT_OK, resultOf(response))
    }

    /** Hands over the one credential whose row was tapped. */
    private suspend fun replyWith(credentialId: Long, form: ParsedForm) {
        val credential = revealCredential(credentialId)
        if (credential == null) {
            // Said out loud, because the alternative is a row that does nothing when tapped.
            Toast.makeText(this, "This password could not be read.", Toast.LENGTH_LONG).show()
            setResult(RESULT_CANCELED)
            return
        }

        val result = resultOf(AutofillResponseBuilder.filled(this, form, credential))
        // Otherwise the system keeps the answer and can fill this form again without asking, which
        // would leave a readable password outside the vault after it had locked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            result.putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT_EPHEMERAL_DATASET, true)
        }
        setResult(RESULT_OK, result)
    }

    private fun resultOf(value: Parcelable?): Intent =
        Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, value)

    companion object {
        private const val EXTRA_PACKAGE = "vaultkeeper.autofill.package"
        private const val EXTRA_WEB_DOMAIN = "vaultkeeper.autofill.web_domain"
        private const val EXTRA_USERNAME_ID = "vaultkeeper.autofill.username_id"
        private const val EXTRA_PASSWORD_ID = "vaultkeeper.autofill.password_id"
        private const val EXTRA_CREDENTIAL_ID = "vaultkeeper.autofill.credential_id"

        /**
         * What the framework launches when a row is tapped: [credentialId]'s row, or the "Unlock
         * vault" row when it is [Credential.NO_ID].
         *
         * The PendingIntent is mutable because the framework writes the session's own extras into
         * it before sending. That is also why every extra is always present, even when it is null
         * or NO_ID: the app being filled does the sending, extras can be added at that point but
         * not replaced, and one left out would be one it could supply. An app that could name a
         * credential id could ask for any password in the vault.
         *
         * The random identifier makes each PendingIntent its own. Android otherwise treats two
         * intents that differ only in extras as the same one, so building the dropdown for a
         * second form would cancel, or worse redirect, the rows still showing on the first.
         */
        fun sender(context: Context, form: ParsedForm, credentialId: Long): IntentSender {
            val intent = Intent(context, AutofillUnlockActivity::class.java).apply {
                identifier = UUID.randomUUID().toString()
                putExtra(EXTRA_PACKAGE, form.target.packageName)
                putExtra(EXTRA_WEB_DOMAIN, form.target.webDomain)
                putExtra(EXTRA_USERNAME_ID, form.usernameId)
                putExtra(EXTRA_PASSWORD_ID, form.passwordId)
                putExtra(EXTRA_CREDENTIAL_ID, credentialId)
            }
            return PendingIntent
                .getActivity(context, 0, intent, PendingIntent.FLAG_MUTABLE)
                .intentSender
        }

        /**
         * Rebuilds the form, or null if this intent did not come from [sender].
         *
         * IntentCompat rather than getParcelableExtra: the type-safe overload is API 33 and the
         * untyped one is deprecated in the same release, so on minSdk 29 the androidx shim is the
         * only way to read this without either a version branch or a deprecation warning.
         */
        private fun Intent.parsedForm(): ParsedForm? {
            val packageName = getStringExtra(EXTRA_PACKAGE)?.takeIf { it.isNotBlank() } ?: return null
            val usernameId = IntentCompat.getParcelableExtra(
                this, EXTRA_USERNAME_ID, AutofillId::class.java,
            )
            val passwordId = IntentCompat.getParcelableExtra(
                this, EXTRA_PASSWORD_ID, AutofillId::class.java,
            )
            if (usernameId == null && passwordId == null) return null

            return ParsedForm(
                target = AutofillTarget(
                    packageName = packageName,
                    webDomain = getStringExtra(EXTRA_WEB_DOMAIN),
                ),
                usernameId = usernameId,
                passwordId = passwordId,
            )
        }
    }
}
