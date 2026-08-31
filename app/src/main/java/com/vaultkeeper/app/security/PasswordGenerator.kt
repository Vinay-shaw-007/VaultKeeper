package com.vaultkeeper.app.security

import java.security.SecureRandom
import java.util.Collections

// LEARN: Why SecureRandom and never kotlin.random.Random, at the implementation level. Kotlin's
// default Random is a fast pseudo-random generator (an xorwow-style PRNG; java.util.Random is a
// 48-bit linear congruential generator) whose entire future output is determined by a small seed
// -- and that seed is typically derived from the system clock. Observe a handful of outputs and
// the internal state can be solved for, which means an attacker who sees one generated password,
// or merely knows roughly when it was created, can regenerate the others. That is not a
// theoretical attack; it is how LCG-based token generators get broken.
//
// SecureRandom is a cryptographically secure PRNG: on Android it draws from the OS entropy pool
// (/dev/urandom via the AndroidOpenSSL provider), its internal state is not recoverable from its
// output, and it reseeds. The cost is a few microseconds per password, which is irrelevant for a
// button the user presses occasionally. Note SecureRandom *is* a java.util.Random subclass, which
// is what lets Collections.shuffle below draw its swaps from the secure source rather than a
// default one -- shuffling with an insecure generator would undo the point of the secure draws.
class PasswordGenerator {

    private val secureRandom = SecureRandom()

    /**
     * Generates a password of [length] characters containing at least one character from each of
     * the four classes.
     *
     * Guaranteeing one of each and then shuffling matters: drawing every character uniformly from
     * the combined alphabet would leave a real chance of a 16-character password with no digit,
     * which some sites then reject. The guaranteed characters are placed first and the whole thing
     * is shuffled afterwards, so their positions carry no information.
     */
    fun generate(length: Int = DEFAULT_LENGTH): String {
        require(length >= ALPHABETS.size) {
            "length must be at least ${ALPHABETS.size} to fit one character of each class"
        }

        val characters = ArrayList<Char>(length)
        ALPHABETS.forEach { alphabet -> characters += alphabet.randomChar() }

        val everything = ALPHABETS.joinToString(separator = "")
        repeat(length - ALPHABETS.size) { characters += everything.randomChar() }

        Collections.shuffle(characters, secureRandom)
        return characters.joinToString(separator = "")
    }

    // nextInt(bound) rather than nextInt() % size: the modulo version is biased whenever the
    // alphabet size does not divide 2^31 evenly, making some characters measurably likelier.
    private fun String.randomChar(): Char = this[secureRandom.nextInt(length)]

    companion object {
        const val DEFAULT_LENGTH: Int = 16

        private const val UPPERCASE = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        private const val LOWERCASE = "abcdefghijklmnopqrstuvwxyz"
        private const val DIGITS = "0123456789"

        // No quotes, backslash or backtick: those are the characters most likely to be mangled by
        // a shell, a CSV export, or a site's own input sanitiser, and dropping them costs
        // negligible entropy compared to the support burden of a password that will not paste.
        private const val SYMBOLS = "!#$%&()*+,-./:;<=>?@[]^_{|}~"

        private val ALPHABETS = listOf(UPPERCASE, LOWERCASE, DIGITS, SYMBOLS)

        /**
         * Size of the combined alphabet every character is drawn from.
         *
         * Derived from [ALPHABETS] rather than written down, so changing a character class cannot
         * leave a stale number behind. Public because the onboarding screen states the resulting
         * entropy on screen, and a figure quoted to the user has to be the one this code actually
         * produces.
         */
        val ALPHABET_SIZE: Int = ALPHABETS.sumOf { it.length }
    }
}
