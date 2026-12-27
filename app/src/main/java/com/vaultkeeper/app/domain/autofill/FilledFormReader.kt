package com.vaultkeeper.app.domain.autofill

/** One screen of a login: its boxes in order, what is typed in them, and every site named on it. */
data class FilledScreen(val fields: List<FilledField>, val domains: Set<String>)

data class FilledField(val kind: AutofillFieldKind, val webDomain: String?, val text: String)

/** A login somebody has just typed into another app. [username] is empty if there was none to see. */
data class FilledLogin(val username: String, val password: String, val webDomain: String?)

// LEARN: Working out which login was just used, from everything that was typed on the way to it.
//
// LoginFormFinder answers a simpler question. To fill a form it is enough to know the first password
// box. To save one it matters what the boxes were for, and two shapes of form get it wrong if you
// only look at the first:
//
//  - Changing a password shows the current one, the new one, and the new one again. Saving the first
//    would replace the stored password with the one that has just stopped working.
//  - Asking for the username on one screen and the password on the next leaves the last screen with
//    no username on it at all.
//
// Whatever this gets wrong, the user sees. The result goes into a form to check and not straight
// into the vault.
object FilledFormReader {

    /** The login typed over [screens], oldest first, or null if no password was typed on any. */
    fun read(screens: List<FilledScreen>): FilledLogin? {
        val index = screens.indexOfLast { screen -> screen.fields.any { it.isTypedPassword } }
        if (index < 0) return null

        val screen = screens[index]
        val anchor = screen.fields.first { it.isTypedPassword }
        val passwords = screen.fields
            .filter { it.isTypedPassword && it.webDomain == anchor.webDomain }
            .map { it.text }

        return FilledLogin(
            username = usernameFor(anchor, screens.take(index + 1)),
            password = newest(passwords),
            webDomain = anchor.webDomain ?: screen.domains.singleOrNull(),
        )
    }

    /**
     * The one that is in use from now on.
     *
     * A new password is typed twice to confirm it, so the repeated one is the new one wherever it
     * stands. Without a repeat the last is, because every form asks for the current one first.
     */
    private fun newest(passwords: List<String>): String =
        passwords.firstOrNull { candidate -> passwords.count { it == candidate } > 1 } ?: passwords.last()

    /** From the password's own screen if it is there, and otherwise from the nearest one before it. */
    private fun usernameFor(password: FilledField, screens: List<FilledScreen>): String =
        screens.asReversed().firstNotNullOfOrNull { screen ->
            screen.fields.firstOrNull {
                it.kind == AutofillFieldKind.USERNAME &&
                    it.webDomain == password.webDomain &&
                    it.text.isNotBlank()
            }
        }?.text?.trim().orEmpty()

    /**
     * Some apps hand over bullets or stars in place of what was typed, which must not be saved as
     * though it were the password.
     */
    private val FilledField.isTypedPassword: Boolean
        get() = kind == AutofillFieldKind.PASSWORD &&
            text.isNotBlank() &&
            !text.all { it == '•' || it == '*' }
}
