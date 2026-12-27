package com.vaultkeeper.app.domain.backup

import com.vaultkeeper.app.domain.model.CredentialSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit test: when somebody is told to make a backup, and when they are left alone. */
class BackupRulesTest {

    private val now = 1_000 * DAY

    /** [count] logins last touched [daysAgo] days ago. */
    private fun logins(count: Int, daysAgo: Int = 0) = List(count) {
        val at = now - daysAgo * DAY
        CredentialSummary(
            id = it.toLong(),
            siteName = "Site $it",
            username = "alice",
            createdAtEpochMillis = at,
            updatedAtEpochMillis = at,
        )
    }

    private fun backedUp(daysAgo: Int) = BackupState(lastBackupAt = now - daysAgo * DAY)

    @Test
    fun `an empty vault needs no backup`() {
        assertNull(BackupRules.reminder(emptyList(), BackupState(), now))
        assertNull(BackupRules.reminder(emptyList(), backedUp(400), now))
    }

    @Test
    fun `a first backup is due with five logins, or after three days with one`() {
        assertNull(BackupRules.reminder(logins(4), BackupState(), now))
        assertEquals(BackupReminder(5, null), BackupRules.reminder(logins(5), BackupState(), now))

        assertNull(BackupRules.reminder(logins(1, daysAgo = 2), BackupState(), now))
        assertEquals(BackupReminder(1, null), BackupRules.reminder(logins(1, daysAgo = 3), BackupState(), now))
    }

    @Test
    fun `a backup with everything in it is never too old`() {
        assertNull(BackupRules.reminder(logins(40, daysAgo = 401), backedUp(400), now))
    }

    @Test
    fun `the next one is due with ten changes, or after a month with one`() {
        val old = logins(40, daysAgo = 100)

        assertNull(BackupRules.reminder(old + logins(9), backedUp(1), now))
        assertEquals(10, BackupRules.reminder(old + logins(10), backedUp(1), now)?.unsaved)

        assertNull(BackupRules.reminder(old + logins(1), backedUp(29), now))
        assertEquals(
            BackupReminder(1, now - 30 * DAY),
            BackupRules.reminder(old + logins(1), backedUp(30), now),
        )
    }

    @Test
    fun `not now means two weeks, and off means off`() {
        val snoozed = BackupState(snoozedUntil = BackupRules.snoozeFrom(now))

        assertNull(BackupRules.reminder(logins(9), snoozed, now + 13 * DAY))
        assertEquals(9, BackupRules.reminder(logins(9), snoozed, now + 14 * DAY)?.unsaved)
        assertNull(BackupRules.reminder(logins(9), BackupState(remindersOn = false), now))
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1_000L
    }
}
