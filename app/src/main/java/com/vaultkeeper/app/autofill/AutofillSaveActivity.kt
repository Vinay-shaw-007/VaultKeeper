package com.vaultkeeper.app.autofill

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import com.vaultkeeper.app.domain.autofill.AppSigners
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.BrowserVerifier
import com.vaultkeeper.app.presentation.autofill.Destination
import com.vaultkeeper.app.presentation.autofill.DestinationHeader
import com.vaultkeeper.app.presentation.credential.form.CredentialDraft
import com.vaultkeeper.app.presentation.credential.form.CredentialFormScreen
import com.vaultkeeper.app.presentation.lock.LockScreen
import com.vaultkeeper.app.security.AutoLock
import com.vaultkeeper.app.security.VaultSession
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

// LEARN: Where a login typed into another app becomes an entry in this vault. It is the app's own
// lock screen followed by the app's own form, with the boxes already filled in. So an entry that
// arrives this way passes the same checks as one typed by hand, including the one for an entry that
// is already there, and there is no second way of writing to the vault to keep in step.
//
// The user checks it before it is stored because the boxes were worked out by looking at somebody
// else's screen, and that is sometimes wrong.
@AndroidEntryPoint
class AutofillSaveActivity : FragmentActivity() {

    @Inject
    lateinit var session: VaultSession

    @Inject
    lateinit var autoLock: AutoLock

    @Inject
    lateinit var browsers: BrowserVerifier

    @Inject
    lateinit var signers: AppSigners

    private val viewModel: AutofillSaveViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // There is a password on this screen. See MainActivity.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )

        val form = viewModel.formFor(intent.getStringExtra(EXTRA_TOKEN))
        if (form == null) {
            // Android closed the app before the login could be shown, and it was never written down.
            Toast.makeText(this, "That login was not saved. Add it in VaultKeeper.", Toast.LENGTH_LONG)
                .show()
            finish()
            return
        }

        // See AutofillUnlockActivity.
        autoLock.lockIfExpired()

        val target = AutofillTarget.identify(
            form.packageName, form.login.webDomain, browsers, signers,
        )
        val appName = labelOf(form.packageName)
        val draft = CredentialDraft(
            siteName = target.webDomain ?: appName ?: form.packageName,
            // Only a site somebody trustworthy named. An address made up by an app would later be
            // the reason this login is offered on that site.
            siteUrl = target.webDomain?.let { "https://$it" }.orEmpty(),
            username = form.login.username,
            password = form.login.password,
            target = target,
            // A website is found again by its address.
            link = AutofillLink.to(target, appName)?.takeUnless { it.isWebsite },
        )

        enableEdgeToEdge()
        setContent {
            val unlocked by session.unlocked.collectAsState()

            VaultKeeperTheme {
                // The lock screen draws no background of its own.
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (unlocked) {
                        CredentialFormScreen(
                            credentialId = null,
                            draft = draft,
                            header = { DestinationHeader("Signed in to", Destination.of(target, appName)) },
                            onDone = ::finish,
                            onSaved = {
                                Toast.makeText(this, "Saved in VaultKeeper", Toast.LENGTH_SHORT).show()
                                finish()
                            },
                        )
                    } else {
                        LockScreen()
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_TOKEN = "vaultkeeper.autofill.pending_login"

        /**
         * Carries [token] and not the login, for the reason given in PendingLogins. It is the
         * identifier too, because Android takes intents that differ only in extras for the same one.
         */
        fun intent(context: Context, token: String): Intent =
            Intent(context, AutofillSaveActivity::class.java).apply {
                identifier = token
                putExtra(EXTRA_TOKEN, token)
            }

        /** Whether the one for [token] has been started, even if it has yet to appear. */
        fun isStarted(context: Context, token: String): Boolean =
            context.getSystemService(ActivityManager::class.java).appTasks.any {
                it.taskInfo?.baseIntent?.identifier == token
            }
    }
}

/** Holds the login across a rotation, which PendingLogins does not: it gives it up only once. */
@HiltViewModel
class AutofillSaveViewModel @Inject constructor(
    private val pendingLogins: PendingLogins,
) : ViewModel() {

    private var form: FilledForm? = null

    fun formFor(token: String?): FilledForm? {
        if (form == null) form = token?.let(pendingLogins::take)
        return form
    }
}
