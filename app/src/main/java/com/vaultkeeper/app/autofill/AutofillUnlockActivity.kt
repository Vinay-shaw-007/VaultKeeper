package com.vaultkeeper.app.autofill

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.usecase.FindAutofillCredentialsUseCase
import com.vaultkeeper.app.presentation.lock.LockScreen
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

// LEARN: The unlock that stands between another app's login form and this vault. It exists so that
// autofill is not a second door: the datasets are built here, after LockScreen has produced a real
// passphrase, and nothing the service handed the framework earlier contained anything worth having.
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

    // LEARN: Lazy for the same reason as in VaultAutofillService, and even more obviously so: this
    // activity exists precisely to run while the vault is locked, so eagerly resolving something
    // that needs the database guarantees a crash before LockScreen can draw a single key.
    @Inject
    lateinit var findAutofillCredentials: Lazy<FindAutofillCredentialsUseCase>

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

        enableEdgeToEdge()
        setContent {
            VaultKeeperTheme {
                LockScreen(
                    onAuthenticated = { replyWithDatasets(form) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    /**
     * Hands the framework the datasets that could not be built before the unlock.
     *
     * EXTRA_AUTHENTICATION_RESULT is the documented channel: the framework treats the returned
     * FillResponse as though the service had produced it originally, so the user sees the rows
     * appear on the form they were already looking at rather than being sent back to it.
     *
     * A null response is still RESULT_OK. The unlock succeeded and the honest answer is "nothing
     * saved for this app" -- reporting cancellation instead would make a correct empty vault look
     * like a failed PIN.
     */
    private fun replyWithDatasets(form: ParsedForm) {
        lifecycleScope.launch {
            val response = runCatching {
                val matched = findAutofillCredentials.get()(form.target)
                if (matched.isNotEmpty()) {
                    AutofillResponseBuilder.datasets(this@AutofillUnlockActivity, form, matched)
                } else {
                    // Same fallback as the unlocked path in VaultAutofillService, so a user who
                    // had to unlock sees exactly what a user with a warm app sees.
                    AutofillResponseBuilder.datasets(
                        this@AutofillUnlockActivity,
                        form,
                        findAutofillCredentials.get().all(),
                        unmatched = true,
                    )
                }
            }.getOrNull()
            setResult(
                RESULT_OK,
                Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response),
            )
            finish()
        }
    }

    companion object {
        private const val EXTRA_PACKAGE = "vaultkeeper.autofill.package"
        private const val EXTRA_WEB_DOMAIN = "vaultkeeper.autofill.web_domain"
        private const val EXTRA_USERNAME_ID = "vaultkeeper.autofill.username_id"
        private const val EXTRA_PASSWORD_ID = "vaultkeeper.autofill.password_id"

        /**
         * The intent the service wraps in a PendingIntent.
         *
         * The form travels as four extras rather than as one Parcelable because making ParsedForm
         * parcelable would mean adding the kotlin-parcelize plugin to the build for a single class.
         * Note what is *not* in here: no credential, no username, no password. The intent describes
         * the form to be filled, and everything about the vault is fetched on the other side of the
         * unlock, so a leaked intent yields nothing but the name of an app the user was looking at.
         */
        fun intent(context: Context, form: ParsedForm): Intent =
            Intent(context, AutofillUnlockActivity::class.java).apply {
                putExtra(EXTRA_PACKAGE, form.target.packageName)
                putExtra(EXTRA_WEB_DOMAIN, form.target.webDomain)
                putExtra(EXTRA_USERNAME_ID, form.usernameId)
                putExtra(EXTRA_PASSWORD_ID, form.passwordId)
            }

        /**
         * Rebuilds the form, or null if this intent did not come from [intent].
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
