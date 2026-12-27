package com.vaultkeeper.app.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.BrowserVerifier
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.presentation.autofill.AutofillPickerScreen
import com.vaultkeeper.app.presentation.lock.LockScreen
import com.vaultkeeper.app.security.AutoLock
import com.vaultkeeper.app.security.VaultSession
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject

// LEARN: What stands between another app's login form and this vault. A tap on VaultKeeper's row in
// the autofill dropdown opens it: the lock screen if the vault is locked, then the list of logins to
// choose from. The one that is chosen is the only thing that ever leaves.
//
// It reuses LockScreen itself rather than a lookalike, which is the whole point of the screen being
// a plain composable. The PIN keypad, the lockout, the biometric prompt and the self-healing
// enrolment are the same code paths the app's own lock uses, so there is no second implementation
// to keep in step and no cheaper unlock reachable from here.
//
// FragmentActivity for the same reason MainActivity is one: androidx.biometric's public
// BiometricPrompt constructors all take one, and LockScreen looks for exactly that through
// LocalActivity.
@AndroidEntryPoint
class AutofillUnlockActivity : FragmentActivity() {

    @Inject
    lateinit var session: VaultSession

    @Inject
    lateinit var autoLock: AutoLock

    @Inject
    lateinit var browsers: BrowserVerifier

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The same reasoning as MainActivity: this draws a keypad and a list of accounts over
        // another app's login form, and the recents thumbnail is the leak that actually happens.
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
        // unlocked vault is about to be listed without asking for anything.
        autoLock.lockIfExpired()

        val target = AutofillTarget.identify(form.packageName, form.claimedDomain, browsers)
        val appName = labelOf(form.packageName)

        enableEdgeToEdge()
        setContent {
            // Follows the session, as MainActivity does, so the list goes away if the vault locks.
            val unlocked by session.unlocked.collectAsState()

            VaultKeeperTheme {
                // Surface, because the window behind this activity is transparent.
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (unlocked) {
                        AutofillPickerScreen(
                            target = target,
                            appName = appName,
                            onPicked = { replyWith(it, form) },
                            // No result is a cancelled one: Android goes back to the form and
                            // offers the row again the next time a field is tapped.
                            onCancel = ::finish,
                        )
                    } else {
                        LockScreen()
                    }
                }
            }
        }
    }

    /** Hands over the login that was picked. */
    private fun replyWith(credential: Credential, form: ParsedForm) {
        val result = Intent().putExtra(
            AutofillManager.EXTRA_AUTHENTICATION_RESULT,
            AutofillResponseBuilder.filled(this, form, credential),
        )
        // Otherwise the system keeps the answer and can fill this form again without asking, which
        // would leave a readable password outside the vault after it had locked.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            result.putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT_EPHEMERAL_DATASET, true)
        }
        setResult(RESULT_OK, result)
        finish()
    }

    /**
     * The name of the asking app, as its icon is labelled, or null if it cannot be seen.
     *
     * Android hides most other apps from this one. It makes an exception for an app that is waiting
     * for this activity's result, which is the only app this is ever asked about.
     */
    private fun labelOf(packageName: String): String? = try {
        packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    companion object {
        private const val EXTRA_PACKAGE = "vaultkeeper.autofill.package"
        private const val EXTRA_CLAIMED_DOMAIN = "vaultkeeper.autofill.claimed_domain"
        private const val EXTRA_USERNAME_ID = "vaultkeeper.autofill.username_id"
        private const val EXTRA_PASSWORD_ID = "vaultkeeper.autofill.password_id"

        /**
         * What the framework launches when the row is tapped.
         *
         * The PendingIntent is mutable because the framework writes the session's own extras into
         * it before sending. That is also why every extra is always present, even when it is null:
         * the app being filled does the sending, extras can be added at that point but not
         * replaced, and one left out would be one it could supply.
         *
         * The random identifier makes each PendingIntent its own. Android otherwise treats two
         * intents that differ only in extras as the same one, so building the dropdown for a
         * second form would cancel, or worse redirect, the row still showing on the first.
         */
        fun sender(context: Context, form: ParsedForm): IntentSender {
            val intent = Intent(context, AutofillUnlockActivity::class.java).apply {
                identifier = UUID.randomUUID().toString()
                putExtra(EXTRA_PACKAGE, form.packageName)
                putExtra(EXTRA_CLAIMED_DOMAIN, form.claimedDomain)
                putExtra(EXTRA_USERNAME_ID, form.usernameId)
                putExtra(EXTRA_PASSWORD_ID, form.passwordId)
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
                packageName = packageName,
                claimedDomain = getStringExtra(EXTRA_CLAIMED_DOMAIN),
                usernameId = usernameId,
                passwordId = passwordId,
            )
        }
    }
}
