package com.vaultkeeper.app.security

import com.nulabinc.zxcvbn.Zxcvbn
import com.vaultkeeper.app.domain.password.PasswordStrength
import com.vaultkeeper.app.domain.password.StrengthUnavailable

// LEARN: zxcvbn estimates how many guesses a password would survive by trying to explain it: as a
// leaked password, a word, a name, a date, a run of keys, any of those with a 3 for an e, or several
// in a row. That is close to how guessing is really done. It is the Java copy of the library Dropbox
// wrote, it runs entirely on the phone, and its lists come inside it.
//
// Those lists are files in the jar, and on a small number of phones Android fails to find them (its
// issue 187). The library then throws while it is being made. So it is made here, on first use, and
// that failure becomes an answer the screen can give. In a constructor it would be a crash, and at
// startup it would be a crash for people who never open this screen.
class ZxcvbnPasswordStrength : PasswordStrength {

    private val zxcvbn by lazy { Zxcvbn() }

    override fun isWeak(password: String, about: List<String>): Boolean {
        val estimator = try {
            zxcvbn
        } catch (e: IllegalStateException) {
            throw StrengthUnavailable(e)
        }
        // Its running time grows with the square of the length and worse. A hundred characters is
        // the limit its authors suggest, and anything still weak by then is one thing repeated.
        val words = about.flatMap { it.split(NOT_IN_A_WORD) + it }.filter { it.length > 2 }
        return estimator.measure(password.take(MAX_LENGTH), words).score < SAFE_SCORE
    }

    private companion object {
        const val MAX_LENGTH = 100

        /** On its scale of 0 to 4, where 3 means that a hundred million guesses would not do it. */
        const val SAFE_SCORE = 3

        val NOT_IN_A_WORD = Regex("[^\\p{L}\\p{N}]+")
    }
}
