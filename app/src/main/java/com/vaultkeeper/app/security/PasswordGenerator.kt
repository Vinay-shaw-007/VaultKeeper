package com.vaultkeeper.app.security

import com.vaultkeeper.app.domain.password.PasswordRecipe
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
     * Generates a password by [recipe], containing at least one character of each kind it allows.
     *
     * Guaranteeing one of each and then shuffling matters: drawing every character uniformly from
     * the combined alphabet would leave a real chance of a 16-character password with no digit,
     * which some sites then reject. The guaranteed characters are placed first and the whole thing
     * is shuffled afterwards, so their positions carry no information.
     */
    fun generate(recipe: PasswordRecipe = PasswordRecipe()): String {
        val alphabets = recipe.alphabets
        val characters = ArrayList<Char>(recipe.length)
        alphabets.forEach { alphabet -> characters += alphabet.randomChar() }

        val everything = alphabets.joinToString(separator = "")
        repeat(recipe.length - alphabets.size) { characters += everything.randomChar() }

        Collections.shuffle(characters, secureRandom)
        return characters.joinToString(separator = "")
    }

    // nextInt(bound) rather than nextInt() % size: the modulo version is biased whenever the
    // alphabet size does not divide 2^31 evenly, making some characters measurably likelier.
    private fun String.randomChar(): Char = this[secureRandom.nextInt(length)]
}
