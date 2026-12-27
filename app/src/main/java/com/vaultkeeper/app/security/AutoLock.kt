package com.vaultkeeper.app.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// LEARN: Locks the vault once the app has been off screen for a while. Without this an unlock
// lasted as long as the process did, which on a modern phone is days: anyone handed an unlocked
// phone found an open vault, and autofill kept answering without asking.
//
// A deadline *and* a timer, because neither works alone. The timer is what drops the key while the
// user is elsewhere, but Android freezes background processes and a frozen process runs no timers.
// The deadline is a comparison against the clock, so it is right however long the process was
// frozen -- but only when something asks. lockIfExpired() is that question, and it has to be asked
// at each way in: an activity starting, and an autofill request.
//
// The clock is elapsedRealtime rather than wall time: it keeps counting while the phone sleeps, and
// a user (or a thief) cannot wind it back in Settings.
//
// How long is the user's choice (LockTimeout). It is read as the app leaves the screen and turned
// into a time to lock at, so one that has started counting cannot be changed from under it.
//
// Time off screen rather than time since the last touch. Reading a long password off this screen
// into another device is a normal thing to do and involves no touches at all, and the screen
// switching itself off counts as leaving anyway.
//
// Main thread only. Activity callbacks and AutofillService requests both arrive there, and the
// scope handed in must run there too, so there is nothing here to synchronise.
class AutoLock(
    private val session: VaultSession,
    private val scope: CoroutineScope,
    private val elapsedMillis: () -> Long,
    private val timeoutMillis: () -> Long,
) {

    private var startedActivities = 0

    /** When the vault stops being allowed to stay open; null while an activity is showing. */
    private var lockAt: Long? = null

    private var timer: Job? = null

    fun onActivityStarted() {
        // Asked before the deadline is discarded, and before the activity draws its first frame.
        lockIfExpired()
        startedActivities++
        lockAt = null
        timer?.cancel()
    }

    /**
     * [restarting] is true when Android is replacing the activity, as it does on a rotation. The
     * new one starts a moment after the old one stops, so for that moment nothing is on screen.
     * Somebody who chose to lock immediately did not mean when they turn the phone.
     */
    fun onActivityStopped(restarting: Boolean) {
        startedActivities--
        if (startedActivities > 0) return

        val timeout = timeoutMillis().coerceAtLeast(if (restarting) RESTART_MILLIS else 0L)
        lockAt = elapsedMillis() + timeout
        timer?.cancel()
        timer = scope.launch {
            delay(timeout)
            session.lock()
        }
    }

    /** Locks the vault if it has been out of sight for longer than it may stay open. */
    fun lockIfExpired() {
        val deadline = lockAt ?: return
        if (elapsedMillis() >= deadline) session.lock()
    }

    private companion object {
        /** Far longer than replacing an activity takes, and still a lock if it never finishes. */
        const val RESTART_MILLIS = 5_000L
    }
}
