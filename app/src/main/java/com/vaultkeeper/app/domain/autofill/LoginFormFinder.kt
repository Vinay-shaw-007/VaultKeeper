package com.vaultkeeper.app.domain.autofill

/**
 * A text box on the asking screen. [webDomain] is the site of the page it is part of.
 *
 * [Id] is Android's AutofillId, left generic because domain has no Android in it.
 */
data class FormField<out Id>(val id: Id, val kind: AutofillFieldKind, val webDomain: String?)

/** The boxes to fill, and the site they belong to. At least one of the first two ids is present. */
data class LoginFields<out Id>(
    val usernameId: Id?,
    val passwordId: Id?,
    val webDomain: String?,
    /** Further password boxes on the same page. Never filled, but watched when saving. */
    val otherPasswordIds: List<Id> = emptyList(),
)

// LEARN: Choosing which boxes on a screen are the login form, and which website that form is from.
//
// The second half matters because one web page can contain another. An advert inside github.com is a
// page of its own from a different site, and it can have a password box in it. The form used to be
// labelled with the first site named anywhere on the screen, so a box inside that advert would have
// been filled as if it were GitHub's. Now the site is the one the password box itself is part of,
// and a username box from some other site is not filled along with it.
//
// This is only as good as what the browser reports. One built on Chromium names the main page alone,
// even for a box inside an embedded page, and from here the two cannot be told apart.
object LoginFormFinder {

    /**
     * Picks the login form out of [fields], which are in the order they appear on screen.
     *
     * [domainsOnScreen] is every site named anywhere, for browsers that put the name somewhere other
     * than around the form. It is only used when there is one, so that there is nothing to confuse.
     */
    fun <Id> find(fields: List<FormField<Id>>, domainsOnScreen: Set<String>): LoginFields<Id>? {
        // The first of each. A form with two password boxes is a sign-up form confirming a new one,
        // and filling the confirmation from the vault is not useful.
        val password = fields.firstOrNull { it.kind == AutofillFieldKind.PASSWORD }
        val anchor = password
            ?: fields.firstOrNull { it.kind == AutofillFieldKind.USERNAME }
            ?: return null
        val username = fields.firstOrNull {
            it.kind == AutofillFieldKind.USERNAME && it.webDomain == anchor.webDomain
        }

        return LoginFields(
            usernameId = username?.id,
            passwordId = password?.id,
            webDomain = anchor.webDomain ?: domainsOnScreen.singleOrNull(),
            otherPasswordIds = fields
                .filter { it.kind == AutofillFieldKind.PASSWORD && it.webDomain == anchor.webDomain }
                .drop(1)
                .map { it.id },
        )
    }
}
