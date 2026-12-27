package com.vaultkeeper.app.domain.autofill

import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM unit test for the half of form parsing that can be tested off a device.
 *
 * An AssistStructure cannot be built outside the framework, so the tree walk in
 * AutofillStructureParser has no unit test and never will. Everything it *decides* was moved here
 * for exactly that reason, and these are the cases that decide whether a password lands in the
 * right box.
 */
class AutofillFieldClassifierTest {

    @Test
    fun `the platform hint constants this app hardcodes still say what it thinks`() {
        // Domain must not import android.view.View, so the three hint strings are duplicated as
        // literals in AutofillFieldClassifier. This is the guard on that duplication: the test
        // source may import View, and a String constant is inlined at compile time, so this
        // compares the two without needing a device.
        assertEquals(View.AUTOFILL_HINT_USERNAME, AutofillFieldClassifier.Hints.USERNAME)
        assertEquals(View.AUTOFILL_HINT_EMAIL_ADDRESS, AutofillFieldClassifier.Hints.EMAIL_ADDRESS)
        assertEquals(View.AUTOFILL_HINT_PASSWORD, AutofillFieldClassifier.Hints.PASSWORD)
    }

    // ---- The app told us --------------------------------------------------------------------

    @Test
    fun `declared hints are believed`() {
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("username"))),
        )
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("password"))),
        )
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("emailAddress"))),
        )
    }

    @Test
    fun `the W3C autocomplete tokens browsers forward are understood`() {
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("current-password"))),
        )
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("new-password"))),
        )
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("email"))),
        )
    }

    @Test
    fun `a password box the app gave no hint is one all the same`() {
        // The hint Android adds by itself. Taking it for a hint about something else meant that
        // apps which say nothing about their boxes were never filled.
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(
                FieldSignals(autofillHints = listOf("passwordAuto"), isPasswordInputType = true),
            ),
        )
    }

    @Test
    fun `the boxes for creating an account count`() {
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("newUsername"))),
        )
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(FieldSignals(autofillHints = listOf("newPassword"))),
        )
    }

    @Test
    fun `a field hinted both ways is a password`() {
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(
                FieldSignals(autofillHints = listOf("username", "current-password")),
            ),
        )
    }

    @Test
    fun `a hint this app has no business filling is left alone`() {
        // The important half of believing hints: a declared credit-card field is not a candidate
        // for name guessing, even though "creditCardNumber" contains no password word either way.
        assertEquals(
            AutofillFieldKind.IGNORED,
            AutofillFieldClassifier.classify(
                FieldSignals(
                    autofillHints = listOf("creditCardNumber"),
                    idEntry = "card_password_field",
                ),
            ),
        )
    }

    // ---- Nothing declared -------------------------------------------------------------------

    @Test
    fun `a password input type is enough on its own`() {
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(
                FieldSignals(idEntry = "field_3", isPasswordInputType = true),
            ),
        )
    }

    @Test
    fun `names are the last resort and password words win`() {
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(FieldSignals(idEntry = "login_password")),
        )
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillFieldClassifier.classify(FieldSignals(idEntry = "login_email")),
        )
        // Both vocabularies present: a box named for both is far likelier to be the password one.
        assertEquals(
            AutofillFieldKind.PASSWORD,
            AutofillFieldClassifier.classify(FieldSignals(idEntry = "username_password_confirm")),
        )
    }

    @Test
    fun `visible hint text counts as a name`() {
        assertEquals(
            AutofillFieldKind.USERNAME,
            AutofillFieldClassifier.classify(FieldSignals(hintText = "Email address")),
        )
    }

    @Test
    fun `an unremarkable field is ignored`() {
        // The case that protects a search box from being filled with a password.
        assertEquals(
            AutofillFieldKind.IGNORED,
            AutofillFieldClassifier.classify(FieldSignals(idEntry = "search_query", hintText = "Search")),
        )
        assertEquals(
            AutofillFieldKind.IGNORED,
            AutofillFieldClassifier.classify(FieldSignals()),
        )
    }

    @Test
    fun `anything that cannot hold text is ignored whatever it is called`() {
        assertEquals(
            AutofillFieldKind.IGNORED,
            AutofillFieldClassifier.classify(
                FieldSignals(
                    autofillHints = listOf("password"),
                    idEntry = "password_label",
                    isPasswordInputType = true,
                    acceptsText = false,
                ),
            ),
        )
    }
}
