package com.vaultkeeper.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.vaultkeeper.app.domain.backup.BackupLog
import com.vaultkeeper.app.domain.backup.BackupState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

// LEARN: Wall-clock time, where the lock and the PIN wait use the time since the phone was started.
// Those must not be fooled by somebody changing the clock. Here the clock is only compared with the
// "last changed" times in the vault, which come from the same clock, and the worst a wrong one can do
// is remind somebody early or late.
/** [BackupLog] backed by private SharedPreferences. */
class SharedPreferencesBackupLog(private val context: Context) : BackupLog {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    private val _state by lazy { MutableStateFlow(read()) }
    override val state: StateFlow<BackupState> get() = _state.asStateFlow()

    override fun update(change: (BackupState) -> BackupState) {
        val new = _state.updateAndGet(change)
        preferences.edit {
            putLong(KEY_LAST_BACKUP, new.lastBackupAt ?: NEVER)
            putLong(KEY_SNOOZED_UNTIL, new.snoozedUntil)
            putBoolean(KEY_REMINDERS_ON, new.remindersOn)
        }
    }

    private fun read() = BackupState(
        lastBackupAt = preferences.getLong(KEY_LAST_BACKUP, NEVER).takeIf { it != NEVER },
        snoozedUntil = preferences.getLong(KEY_SNOOZED_UNTIL, 0L),
        remindersOn = preferences.getBoolean(KEY_REMINDERS_ON, true),
    )

    private companion object {
        const val PREFERENCES_NAME = "backup_log"
        const val KEY_LAST_BACKUP = "last_backup_at"
        const val KEY_SNOOZED_UNTIL = "snoozed_until"
        const val KEY_REMINDERS_ON = "reminders_on"
        const val NEVER = -1L
    }
}
