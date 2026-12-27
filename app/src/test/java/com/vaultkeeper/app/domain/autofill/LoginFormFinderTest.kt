package com.vaultkeeper.app.domain.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit test: which boxes on a screen are the login form, and whose form it is. */
class LoginFormFinderTest {

    private fun username(id: Int, domain: String? = null) =
        FormField(id, AutofillFieldKind.USERNAME, domain)

    private fun password(id: Int, domain: String? = null) =
        FormField(id, AutofillFieldKind.PASSWORD, domain)

    private fun find(vararg fields: FormField<Int>, domains: Set<String> = emptySet()) =
        LoginFormFinder.find(fields.toList(), domains)

    @Test
    fun `an app's form is its first username box and its first password box`() {
        val form = find(username(1), FormField(2, AutofillFieldKind.IGNORED, null), password(3), password(4))

        // The second password box is where a new password is confirmed. It is watched, never filled.
        assertEquals(
            LoginFields(usernameId = 1, passwordId = 3, webDomain = null, otherPasswordIds = listOf(4)),
            form,
        )
    }

    @Test
    fun `half a form is still a form`() {
        assertEquals(LoginFields(null, 1, null), find(password(1)))
        assertEquals(LoginFields(1, null, null), find(username(1)))
        assertNull(find(FormField(1, AutofillFieldKind.IGNORED, null)))
    }

    @Test
    fun `a password box in an embedded page belongs to the embedded page`() {
        // An advert on github.com with a password box of its own. Everything on the screen used to
        // count as GitHub, so this is the box GitHub's password would have gone into.
        val form = find(
            username(1, "github.com"),
            password(2, "ads.example"),
            domains = setOf("github.com", "ads.example"),
        )

        assertEquals(LoginFields(usernameId = null, passwordId = 2, webDomain = "ads.example"), form)
    }

    @Test
    fun `a site named elsewhere on the screen counts only when it is the only one`() {
        assertEquals("github.com", find(password(1), domains = setOf("github.com"))?.webDomain)
        assertNull(find(password(1), domains = setOf("github.com", "ads.example"))?.webDomain)
    }
}
