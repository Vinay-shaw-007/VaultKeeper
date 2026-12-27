package com.vaultkeeper.app.domain.autofill

import com.vaultkeeper.app.domain.model.CredentialSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: who gets to say which website is on the screen. */
class AutofillTargetTest {

    private val gitHub = CredentialSummary(
        id = 1,
        siteName = "GitHub",
        siteUrl = "https://github.com",
        username = "alice",
    )

    private val onlyChrome = BrowserVerifier { it == "com.android.chrome" }
    private val nobody = AppSigners { emptyList() }

    @Test
    fun `a recognised browser is believed`() {
        val target = AutofillTarget.identify("com.android.chrome", "github.com", onlyChrome, nobody)

        assertEquals("github.com", target.webDomain)
        assertNull(target.unverifiedDomain)
        assertTrue(AutofillMatching.matches(gitHub, target))
    }

    @Test
    fun `any other app that claims to show a site is not offered that site's login`() {
        val target = AutofillTarget.identify("com.free.wallpapers", "github.com", onlyChrome, nobody)

        assertNull(target.webDomain)
        assertFalse(AutofillMatching.matches(gitHub, target))
        // Kept, so that the user can be told what was claimed.
        assertEquals("github.com", target.unverifiedDomain)
    }

    @Test
    fun `an app with a web page inside it is still matched as itself`() {
        // GitHub's own app showing GitHub's own login page. Refusing to believe the site must not
        // cost it the match its package name earns.
        val target = AutofillTarget.identify("com.github.android", "github.com", onlyChrome, nobody)

        assertTrue(AutofillMatching.matches(gitHub, target))
    }

    @Test
    fun `a blank site is no claim at all`() {
        val target = AutofillTarget.identify("com.free.wallpapers", "  ", onlyChrome, nobody)

        assertNull(target.webDomain)
        assertNull(target.unverifiedDomain)
    }
}
