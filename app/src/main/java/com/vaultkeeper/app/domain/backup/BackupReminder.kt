package com.vaultkeeper.app.domain.backup

import com.vaultkeeper.app.domain.model.CredentialInfo
import kotlinx.coroutines.flow.StateFlow

data class BackupState(
    /** When the last backup was taken, or null if none ever was on this phone. */
    val lastBackupAt: Long? = null,
    /** Not to be reminded before this moment. */
    val snoozedUntil: Long = 0L,
    /** Whether to remind at all. */
    val remindersOn: Boolean = true,
)

/**
 * What is remembered about backups. Kept outside the vault, because when a file was last written is
 * no secret. A flow, so that the reminder on the list goes away when the backup screen has done it.
 */
interface BackupLog {
    val state: StateFlow<BackupState>

    fun update(change: (BackupState) -> BackupState)
}

/** Why a reminder is on screen: how many logins are in no backup, and when the last one was made. */
data class BackupReminder(val unsaved: Int, val lastBackupAt: Long?)

// LEARN: When to say "make a backup". Nothing here is copied to a cloud, on purpose, so a lost phone
// takes the vault with it unless there is a file. Most people learn that afterwards.
//
// It is said on the list and not as a notification. That would need a permission, and would put the
// words "password manager" on the lock screen. It is said rarely, and only when it is true: never to
// somebody whose last backup has everything in it, because a reminder that is wrong once is read as
// decoration from then on.
object BackupRules {

    /** A vault this size is worth a file at once. */
    private const val MANY = 5

    /** A smaller one gets a few days, so that this is not the first thing anybody sees here. */
    private const val GRACE_DAYS = 3L

    /** With a backup already made, this many missing from it, or this long since, is worth a word. */
    private const val MANY_SINCE = 10
    private const val STALE_DAYS = 30L

    private const val SNOOZE_DAYS = 14L
    private const val DAY_MILLIS = 24 * 60 * 60 * 1_000L

    /** How many of [entries] were added or changed since the last backup. */
    fun unsaved(entries: List<CredentialInfo>, lastBackupAt: Long?): Int =
        if (lastBackupAt == null) entries.size else entries.count { it.updatedAtEpochMillis > lastBackupAt }

    /** What to remind about at [now], or null. */
    fun reminder(entries: List<CredentialInfo>, state: BackupState, now: Long): BackupReminder? {
        if (!state.remindersOn || now < state.snoozedUntil) return null
        val last = state.lastBackupAt
        val unsaved = unsaved(entries, last)
        val due = when {
            unsaved == 0 -> false
            last != null -> unsaved >= MANY_SINCE || now - last >= STALE_DAYS * DAY_MILLIS
            else -> unsaved >= MANY || now - entries.minOf { it.createdAtEpochMillis } >= GRACE_DAYS * DAY_MILLIS
        }
        return if (due) BackupReminder(unsaved, last) else null
    }

    fun snoozeFrom(now: Long): Long = now + SNOOZE_DAYS * DAY_MILLIS
}
