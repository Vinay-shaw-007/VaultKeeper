package com.vaultkeeper.app.domain.update

/** What there is to say about a newer version of this app. */
enum class AppUpdate {
    /** Nothing: this is the newest, one is being fetched, or nobody could be asked. */
    NONE,

    /** The Play Store has a newer version. */
    AVAILABLE,

    /** A newer version is on the phone and waits for a restart. */
    READY,
}

/** When the user was last asked about an update, in wall-clock time. Null for never. */
interface UpdateLog {
    var lastAskedAt: Long?
}

// LEARN: How often "there is an update" may be said. Once a week at most, and it does not matter what
// the answer was: somebody who said yes and lost the connection is not better served by being asked
// again at the next unlock, and the Play Store updates most phones by itself anyway.
object UpdateRules {

    private const val WEEK_MILLIS = 7 * 24 * 60 * 60 * 1_000L

    /** A time in the future means the clock has been set back. Then the wait could be of any length. */
    fun mayAsk(lastAskedAt: Long?, now: Long): Boolean =
        lastAskedAt == null || lastAskedAt > now || now - lastAskedAt >= WEEK_MILLIS
}
