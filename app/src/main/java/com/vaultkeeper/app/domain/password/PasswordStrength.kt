package com.vaultkeeper.app.domain.password

// LEARN: How easy a password is to guess, asked through an interface because the answer comes from a
// library with lists of real leaked passwords in it, and the rules around it are worth testing
// without them. Counting character classes instead would be simpler and wrong: "P@ssw0rd1" has all
// four and is among the first things anybody tries.
fun interface PasswordStrength {

    /**
     * Whether [password] would be guessed quickly.
     *
     * [about] is what somebody attacking this login already knows, such as the username and the name
     * of the site. A password built from those is weak however rare it is elsewhere.
     *
     * @throws StrengthUnavailable if the lists cannot be read, which is not the same as "strong".
     */
    fun isWeak(password: String, about: List<String>): Boolean
}

class StrengthUnavailable(cause: Throwable) : Exception(cause)
