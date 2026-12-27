package com.vaultkeeper.app.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The three things this app does to the system clipboard.
 *
 * An interface for the same reason KeyProvider is one: ClipboardManager does not exist on a JVM,
 * and the rule for when a clip may be wiped is worth testing without a phone.
 */
interface ClipboardAccess {
    fun write(label: String, text: String, sensitive: Boolean)

    /** The label of the current clip, or null if it is empty or this app may not look at it. */
    fun currentLabel(): String?

    fun clear()
}

/** Finishes a wipe if this process is frozen or killed before its own timer runs. */
interface ClipboardWipeBackstop {
    fun schedule(delayMillis: Long)
    fun cancel()
}

// LEARN: Clipboard handling for secrets is mostly a study in what the platform will not let you do.
//
// 1. Reading needs window focus; writing does not. Since Android 10 (this app's minSdk) an app that
//    is not in front gets null from getPrimaryClip() and from getPrimaryClipDescription() alike,
//    but clearPrimaryClip() is a write and always works. This class used to believe clearing needed
//    focus too, so it waited for the user to come back -- which meant that after copying a password
//    and switching to a browser, the ordinary case, it was never wiped at all.
// 2. So when the timer fires in the background, this app cannot tell whether the clipboard still
//    holds its password or something the user has copied since. It clears either way. Losing a
//    copied sentence is an annoyance; leaving a password behind is the thing the "clears in 30s"
//    message promised would not happen. When it *can* look, it does, and leaves other clips alone.
// 3. It looks at the label, never the contents. On Android 12+ getPrimaryClip() raises a
//    "VaultKeeper pasted from your clipboard" toast, so the cleanup would accuse itself of
//    snooping. The description carries no toast, and the password is never read back into memory.
// 4. EXTRA_IS_SENSITIVE (API 33+) keeps the password out of the clipboard preview chip that
//    Android 13 shows on copy. Below 33 there is no such flag and nothing to do about it.
//
// LEARN: The countdown lives *here*, in an application-scoped singleton, and not in the detail
// screen's ViewModel where it started out. A viewModelScope is cancelled when the user navigates
// back, so the wipe was being silently abandoned by the most ordinary gesture there is: copy a
// password, press back, and it sat on the clipboard forever. A security timer must not be scoped
// to the screen that happened to start it -- verified on device before and after this change.
//
// The process is not a safe scope either, since Android freezes and kills background processes.
// That is what [backstop] is for.
class SecureClipboard(
    private val clipboard: ClipboardAccess,
    private val backstop: ClipboardWipeBackstop,
    private val scope: CoroutineScope,
) {

    private var wipeJob: Job? = null

    /** Copies a value that is not secret, e.g. a username. No auto-clear, no sensitive flag. */
    fun copyOrdinary(text: String) {
        // This replaces whatever was there, so a wipe still pending for a password would only
        // destroy the username the user is about to paste.
        cancelWipe()
        clipboard.write(LABEL_ORDINARY, text, sensitive = false)
    }

    /**
     * Copies a password: flagged sensitive where supported, labelled so it can be recognised, and
     * scheduled for erasure [WIPE_DELAY_MILLIS] from now wherever the user goes in the meantime.
     */
    fun copySecret(text: String) {
        cancelWipe()
        clipboard.write(LABEL_SECRET, text, sensitive = true)

        backstop.schedule(WIPE_DELAY_MILLIS)
        wipeJob = scope.launch {
            delay(WIPE_DELAY_MILLIS)
            wipe()
        }
    }

    /** Clears the clipboard, unless it can be seen to hold something this app did not put there. */
    fun wipe() {
        val label = clipboard.currentLabel()
        if (label == null || label == LABEL_SECRET) clipboard.clear()
        backstop.cancel()
    }

    private fun cancelWipe() {
        wipeJob?.cancel()
        backstop.cancel()
    }

    companion object {
        // The label is visible to other apps reading clip metadata, so it names the app rather
        // than the content -- "VaultKeeper password" would advertise what is worth stealing.
        const val LABEL_SECRET: String = "VaultKeeper protected value"
        const val LABEL_ORDINARY: String = "VaultKeeper"

        const val WIPE_DELAY_MILLIS: Long = 30_000L
    }
}

/** [ClipboardAccess] over the real ClipboardManager. */
class AndroidClipboardAccess(private val context: Context) : ClipboardAccess {

    private val manager: ClipboardManager?
        get() = context.getSystemService()

    override fun write(label: String, text: String, sensitive: Boolean) {
        val clip = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        manager?.setPrimaryClip(clip)
    }

    override fun currentLabel(): String? = manager?.primaryClipDescription?.label?.toString()

    override fun clear() {
        manager?.clearPrimaryClip()
    }
}
