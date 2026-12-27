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
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
) {

    private var startedActivities = 0

    /** When the last activity left the screen; null while one is showing. */
    private var hiddenSince: Long? = null

    private var timer: Job? = null

    fun onActivityStarted() {
        // Asked before the deadline is discarded, and before the activity draws its first frame.
        lockIfExpired()
        startedActivities++
        hiddenSince = null
        timer?.cancel()
    }

    // A rotation stops the old activity and starts the new one a few milliseconds later, so it
    // arms a timer that is cancelled at once. That needs no special case.
    fun onActivityStopped() {
        startedActivities--
        if (startedActivities > 0) return

        hiddenSince = elapsedMillis()
        timer?.cancel()
        timer = scope.launch {
            delay(timeoutMillis)
            session.lock()
        }
    }

    /** Locks the vault if it has been out of sight for longer than it may stay open. */
    fun lockIfExpired() {
        val since = hiddenSince ?: return
        if (elapsedMillis() - since >= timeoutMillis) session.lock()
    }

    companion object {
        /**
         * One minute: long enough to paste a password into another app and come back for the next
         * one, short enough that a phone put down on a table is not an open vault for long.
         */
        const val TIMEOUT_MILLIS: Long = 60_000L
    }
}
