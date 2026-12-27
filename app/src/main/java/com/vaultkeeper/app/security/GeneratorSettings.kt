package com.vaultkeeper.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.vaultkeeper.app.domain.password.CharacterKind
import com.vaultkeeper.app.domain.password.PasswordRecipe

// LEARN: The last choices made in the password generator, so that somebody who always wants twenty
// letters and digits says so once. Only the recipe is kept, never a password made from it, and a
// recipe tells nobody anything: it is what the attacker is assumed to know when the strength is
// worked out.
interface GeneratorSettings {
    var recipe: PasswordRecipe
}

/** [GeneratorSettings] backed by private SharedPreferences. */
class SharedPreferencesGeneratorSettings(private val context: Context) : GeneratorSettings {

    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    // By name, as in LockSettings. Whatever does not make a recipe any more becomes the usual one,
    // because the alternative is a generator that cannot be opened.
    override var recipe: PasswordRecipe
        get() {
            val names = preferences.getStringSet(KEY_KINDS, null) ?: return PasswordRecipe()
            return try {
                PasswordRecipe(
                    length = preferences.getInt(KEY_LENGTH, PasswordRecipe.DEFAULT_LENGTH),
                    kinds = CharacterKind.entries.filter { it.name in names }.toSet(),
                    avoidLookAlikes = preferences.getBoolean(KEY_AVOID_LOOK_ALIKES, false),
                )
            } catch (_: IllegalArgumentException) {
                PasswordRecipe()
            }
        }
        set(value) = preferences.edit {
            putInt(KEY_LENGTH, value.length)
            putStringSet(KEY_KINDS, value.kinds.mapTo(HashSet()) { it.name })
            putBoolean(KEY_AVOID_LOOK_ALIKES, value.avoidLookAlikes)
        }

    private companion object {
        const val PREFERENCES_NAME = "generator_settings"
        const val KEY_LENGTH = "length"
        const val KEY_KINDS = "kinds"
        const val KEY_AVOID_LOOK_ALIKES = "avoid_look_alikes"
    }
}
