package com.vaultkeeper.app.domain.password

import kotlin.math.log2

/** The kinds of character a password can be made of. */
enum class CharacterKind(val characters: String) {
    UPPERCASE("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
    LOWERCASE("abcdefghijklmnopqrstuvwxyz"),
    DIGITS("0123456789"),

    // No quotes, backslash or backtick: those are the characters most likely to be mangled by a
    // shell, a CSV export, or a site's own input sanitiser, and dropping them costs next to nothing
    // compared to a password that will not paste.
    SYMBOLS("!#$%&()*+,-./:;<=>?@[]^_{|}~"),
}

// LEARN: What to make a password from. It exists because sites refuse passwords for reasons that have
// nothing to do with strength: "at most 12 characters", "no special characters", "six digits". With
// only one kind on offer the way round such a rule was to edit the result by hand, and what people
// change by hand is what an attacker tries first.
//
// The rules are in the constructor, so a recipe that cannot be followed cannot exist. The screen
// relies on that when it works out which switches may be turned off.
data class PasswordRecipe(
    val length: Int = DEFAULT_LENGTH,
    val kinds: Set<CharacterKind> = CharacterKind.entries.toSet(),
    /** Leave out characters that are hard to tell apart, for a password that gets typed by hand. */
    val avoidLookAlikes: Boolean = false,
) {
    init {
        require(length in LENGTHS) { "length must be in $LENGTHS" }
        require(kinds.isNotEmpty()) { "a password needs at least one kind of character" }
    }

    /** One string for each kind that is on, in a fixed order. */
    val alphabets: List<String>
        get() = CharacterKind.entries.filter { it in kinds }.map { kind ->
            if (avoidLookAlikes) kind.characters.filterNot(LOOK_ALIKES::contains) else kind.characters
        }

    /**
     * How many bits of guessing a password made this way is worth.
     *
     * A property of the recipe and not of any one password. Scoring the result would mark a random
     * password down whenever it happened to look tidy, though it was no easier to guess.
     */
    val entropyBits: Int get() = (length * log2(alphabets.sumOf { it.length }.toDouble())).toInt()

    companion object {
        const val DEFAULT_LENGTH: Int = 16

        /** Four is a card's PIN. Sixty-four is longer than most sites will take. */
        val LENGTHS: IntRange = 4..64

        private const val LOOK_ALIKES = "O0oIl1|"
    }
}
