package com.vaultkeeper.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** How long the vault may stay open after the app has left the screen. */
enum class LockTimeout(val millis: Long) {
    IMMEDIATELY(0L),
    ONE_MINUTE(60_000L),
    FIVE_MINUTES(5 * 60_000L),
    FIFTEEN_MINUTES(15 * 60_000L),
    ;

    companion object {
        /**
         * One minute: long enough to paste a password into another app and come back for the next
         * one, short enough that a phone put down on a table is not an open vault for long.
         */
        val DEFAULT = ONE_MINUTE
    }
}

// LEARN: The choice of when to lock, kept apart from VaultKeyStore although both are preferences.
// That one holds the records the vault cannot be opened without, and its clear() abandons a vault.
// Whether to wait one minute or five should not be in reach of either.
//
// There is no "never". It would turn one tap into the state this app used to be in, where an unlock
// lasted for days, and nobody who picked it would remember having done so.
interface LockSettings {
    var timeout: LockTimeout
}

/** [LockSettings] backed by private SharedPreferences. */
class SharedPreferencesLockSettings(private val context: Context) : LockSettings {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    // Stored by name, so that adding or reordering choices cannot change what an earlier one meant.
    // A name this build does not know falls back to the default and not to a longer wait.
    override var timeout: LockTimeout
        get() {
            val name = preferences.getString(KEY_TIMEOUT, null)
            return LockTimeout.entries.firstOrNull { it.name == name } ?: LockTimeout.DEFAULT
        }
        set(value) = preferences.edit { putString(KEY_TIMEOUT, value.name) }

    private companion object {
        const val PREFERENCES_NAME = "lock_settings"
        const val KEY_TIMEOUT = "timeout"
    }
}
