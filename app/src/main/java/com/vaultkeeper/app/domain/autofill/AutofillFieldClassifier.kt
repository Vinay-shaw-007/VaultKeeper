package com.vaultkeeper.app.domain.autofill

// LEARN: Deciding what a form field is *for*, kept away from Android so it can be tested against
// the messy real-world inputs it exists to survive. The Android layer walks the AssistStructure and
// reduces each view node to a [FieldSignals]; every judgement about what those signals mean happens
// here. It is the same split as RootDetectionManager, and for the same reason: the interesting
// cases are combinations of inputs, and enumerating them on a device is not practical.
//
// The order of the rules is the whole design. An app that declares autofill hints has told us
// exactly what it wants and is believed without argument. Everything after that is guesswork over
// names developers chose for themselves, and guesswork is kept deliberately timid, because the two
// failure modes are not symmetric: failing to offer a password is an inconvenience the user fixes
// by typing, while filling one into the wrong box can put a password into a search field, a
// username box, or anything else that later gets sent somewhere.

/** What a single form field appears to want. */
enum class AutofillFieldKind {
    USERNAME,
    PASSWORD,

    /** Everything else, including fields this app should keep its hands off. */
    IGNORED,
}

/**
 * Everything the classifier is allowed to look at, lifted off one view node.
 *
 * A data class rather than a pile of parameters so a new signal is a compile error at the one call
 * site that builds it, rather than a silently defaulted argument.
 */
data class FieldSignals(
    /** The app's own declaration, e.g. "username". Authoritative when non-empty. */
    val autofillHints: List<String> = emptyList(),

    /** The resource id's entry name, e.g. "login_password" from @id/login_password. */
    val idEntry: String? = null,

    /** Visible hint or label text, e.g. "Email address". */
    val hintText: String? = null,

    /** True when the input type marks this as a password variation. */
    val isPasswordInputType: Boolean = false,

    /** False for anything that cannot hold text -- buttons, images, labels. */
    val acceptsText: Boolean = true,
)

object AutofillFieldClassifier {

    /**
     * The subset of the platform's autofill hint constants this app acts on, plus the W3C
     * autocomplete tokens browsers forward verbatim from a page's autocomplete attribute.
     *
     * These are string literals rather than references to android.view.View because domain does not
     * depend on Android. They are part of the platform's public contract and have not changed since
     * API 26, and AutofillFieldClassifierTest asserts each one still equals the constant it mirrors
     * -- so the duplication is pinned rather than merely hoped about.
     */
    object Hints {
        const val USERNAME = "username"
        const val EMAIL_ADDRESS = "emailAddress"
        const val PASSWORD = "password"

        /**
         * What Android itself puts on a password box whose app gave it no hint, which is most of
         * them. The constant for it is hidden, so there is nothing to compare this one with. Seen on
         * Android 16. Without it such a box counted as hinted for something else, and those apps
         * were never filled at all.
         */
        const val PASSWORD_AUTO = "passwordAuto"

        /**
         * Other spellings of the same two, in lower case. The ones with a dash are what a browser
         * passes through from autocomplete="current-password" and friends. The "new" ones are how a
         * Compose app marks the boxes for creating an account, which is where a login gets saved.
         */
        val ALSO_USERNAME = setOf("email", "newusername")
        val ALSO_PASSWORD = setOf("current-password", "new-password", "newpassword")
    }

    fun classify(signals: FieldSignals): AutofillFieldKind {
        if (!signals.acceptsText) return AutofillFieldKind.IGNORED

        declaredKind(signals.autofillHints)?.let { return it }

        // An input type the keyboard treats as a password is a strong signal and, unlike a name,
        // one the developer cannot have meant loosely.
        if (signals.isPasswordInputType) return AutofillFieldKind.PASSWORD

        return guessFromNames(signals.idEntry, signals.hintText)
    }

    /** The app said so. Password is checked first: a field hinted both ways is not a username. */
    private fun declaredKind(hints: List<String>): AutofillFieldKind? {
        val normalised = hints.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (normalised.isEmpty()) return null

        if (normalised.any {
                it == Hints.PASSWORD.lowercase() ||
                    it == Hints.PASSWORD_AUTO.lowercase() ||
                    it in Hints.ALSO_PASSWORD
            }
        ) {
            return AutofillFieldKind.PASSWORD
        }
        if (normalised.any {
                it == Hints.USERNAME.lowercase() ||
                    it == Hints.EMAIL_ADDRESS.lowercase() ||
                    it in Hints.ALSO_USERNAME
            }
        ) {
            return AutofillFieldKind.USERNAME
        }
        // Hinted as something this app has no business filling -- a card number, a postcode, a
        // one-time code. Saying IGNORED rather than falling through to the name guesses is the
        // point: the app has already told us, and guessing over the top of that is how a password
        // ends up in a credit-card field.
        return AutofillFieldKind.IGNORED
    }

    /**
     * Last resort: what the developer called it.
     *
     * Substring matching over identifiers, which is unavoidably approximate -- so the vocabulary is
     * small and the password words are checked first, because a field called "password_username_
     * hint" is far more likely to be about a password than a username.
     */
    private fun guessFromNames(idEntry: String?, hintText: String?): AutofillFieldKind {
        val haystack = listOfNotNull(idEntry, hintText)
            .joinToString(" ")
            .lowercase()
        if (haystack.isBlank()) return AutofillFieldKind.IGNORED

        // "passphrase" is included; "passcode" is not, because that is overwhelmingly a PIN or a
        // one-time code rather than the password this app stores.
        if (PASSWORD_WORDS.any { haystack.contains(it) }) return AutofillFieldKind.PASSWORD
        if (USERNAME_WORDS.any { haystack.contains(it) }) return AutofillFieldKind.USERNAME
        return AutofillFieldKind.IGNORED
    }

    private val PASSWORD_WORDS = listOf("password", "passwd", "passphrase", "pwd")
    private val USERNAME_WORDS = listOf("username", "user_name", "userid", "user_id", "email", "login")
}
