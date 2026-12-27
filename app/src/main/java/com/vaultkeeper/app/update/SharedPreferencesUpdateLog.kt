package com.vaultkeeper.app.update

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.vaultkeeper.app.domain.update.UpdateLog

// LEARN: Outside the vault, like the backup log, because the day somebody was asked about an update
// is no secret.
/** [UpdateLog] backed by private SharedPreferences. */
class SharedPreferencesUpdateLog(private val context: Context) : UpdateLog {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override var lastAskedAt: Long?
        get() = preferences.getLong(KEY_LAST_ASKED, NEVER).takeIf { it != NEVER }
        set(value) = preferences.edit { putLong(KEY_LAST_ASKED, value ?: NEVER) }

    private companion object {
        const val PREFERENCES_NAME = "update_log"
        const val KEY_LAST_ASKED = "last_asked_at"
        const val NEVER = -1L
    }
}
