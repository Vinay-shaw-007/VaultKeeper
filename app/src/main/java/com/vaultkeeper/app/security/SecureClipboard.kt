package com.vaultkeeper.app.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// LEARN: Clipboard handling for secrets is mostly a study in what the platform will not let you do.
//
// 1. Since Android 10 (this app's minSdk), getPrimaryClip() returns null unless the app has window
//    focus. So the obvious design -- "in 30 seconds, read the clipboard and clear it if it still
//    holds the password we copied" -- silently never fires in the normal case, where the user has
//    switched to a browser to paste. Worse, on Android 12+ every getPrimaryClip() call raises a
//    "VaultKeeper pasted from your clipboard" toast, so the cleanup would accuse itself of
//    snooping.
// 2. The fix is to identify our own clip by *metadata* instead of content. We tag the ClipData
//    with a distinctive label; clearing reads only getPrimaryClipDescription(), which carries no
//    toast and, being metadata, is what the docs explicitly recommend over getPrimaryClip() when
//    you just need to know what is on the clipboard. The password is never read back into memory.
// 3. Clearing still needs focus, so a deadline that expires while the app is backgrounded cannot
//    act. MainActivity.onResume calls retryPendingWipe() for exactly that case.
// 4. EXTRA_IS_SENSITIVE (API 33+) keeps the password out of the clipboard preview chip that
//    Android 13 shows on copy. Below 33 there is no such flag and nothing to do about it.
//
// LEARN: The countdown lives *here*, in an application-scoped singleton, and not in the detail
// screen's ViewModel where it started out. A viewModelScope is cancelled when the user navigates
// back, so the wipe was being silently abandoned by the most ordinary gesture there is: copy a
// password, press back, and it sat on the clipboard forever. A security timer must not be scoped
// to the screen that happened to start it -- verified on device before and after this change.
class SecureClipboard(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {

    private val clipboardManager: ClipboardManager?
        get() = context.getSystemService()

    private var wipeJob: Job? = null

    /** True while a secret is on the clipboard and its wipe has not yet succeeded. */
    private var wipePending = false

    /** Copies a value that is not secret, e.g. a username. No auto-clear, no sensitive flag. */
    fun copyOrdinary(text: String) {
        clipboardManager?.setPrimaryClip(ClipData.newPlainText(LABEL_ORDINARY, text))
    }

    /**
     * Copies a password: flagged sensitive where supported, labelled so it can be reclaimed, and
     * scheduled for erasure [WIPE_DELAY_SECONDS] seconds from now regardless of where the user
     * navigates in the meantime.
     */
    fun copySecret(text: String) {
        val clip = ClipData.newPlainText(LABEL_SECRET, text).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboardManager?.setPrimaryClip(clip)

        wipeJob?.cancel()
        wipePending = true
        wipeJob = scope.launch {
            delay(WIPE_DELAY_MILLIS)
            attemptWipe()
        }
    }

    /**
     * Retries a wipe whose deadline passed while the app lacked focus.
     *
     * Called from MainActivity.onResume, which is the first moment clipboard access is possible
     * again. A no-op unless a wipe is actually outstanding and its timer has already elapsed.
     */
    fun retryPendingWipe() {
        if (wipePending && wipeJob?.isActive != true) attemptWipe()
    }

    private fun attemptWipe() {
        if (clearIfSecretStillOurs()) wipePending = false
    }

    /**
     * Clears the clipboard if it still holds the password this app put there.
     *
     * @return true when the outcome is settled -- either it was ours and is now cleared, or the
     * clipboard demonstrably holds something else and must be left alone. False means the check
     * could not be made (no window focus, or no clipboard service), so it should be retried.
     */
    private fun clearIfSecretStillOurs(): Boolean {
        val manager = clipboardManager ?: return false
        val label = manager.primaryClipDescription?.label ?: return false

        if (label == LABEL_SECRET) {
            manager.clearPrimaryClip()
        }
        // Either we just cleared it, or someone else's clip has replaced ours and there is
        // nothing left to protect. Both are terminal.
        return true
    }

    private companion object {
        // The label is visible to other apps reading clip metadata, so it names the app rather
        // than the content -- "VaultKeeper password" would advertise what is worth stealing.
        const val LABEL_SECRET = "VaultKeeper protected value"
        const val LABEL_ORDINARY = "VaultKeeper"

        const val WIPE_DELAY_SECONDS = 30
        const val WIPE_DELAY_MILLIS = WIPE_DELAY_SECONDS * 1_000L
    }
}
