package com.vaultkeeper.app.domain.autofill

import com.vaultkeeper.app.domain.model.Credential
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit test -- the autofill rules live in domain precisely so this file can exist.
 *
 * These are the assertions that decide which app gets shown which password, so they are written as
 * statements about behaviour rather than about implementation: what the parser feeds in is an app's
 * package name and, for a browser, the site it is on, and every case below is one of those.
 */
class AutofillMatchingTest {

    private fun credential(
        siteName: String = "GitHub",
        siteUrl: String? = "https://github.com",
    ) = Credential(
        id = 1,
        siteName = siteName,
        siteUrl = siteUrl,
        username = "alice",
        password = "secret",
    )

    /** Every app that names a site here is taken to be a real browser; AutofillTargetTest is about the rest. */
    private fun target(packageName: String, site: String? = null) =
        AutofillTarget.identify(packageName, site, browsers = { true }, signers = { emptyList() })

    // ---- A reported web domain is the only signal that counts -------------------------------

    @Test
    fun `a browser reporting the site matches on that site, not on the browser`() {
        val chromeOnGitHub = target("com.android.chrome", "github.com")

        assertTrue(AutofillMatching.matches(credential(), chromeOnGitHub))
    }

    @Test
    fun `a browser does not offer credentials saved for the browser itself`() {
        // The trap this rule exists for: without it, an entry saved under "Chrome" would be
        // offered on every site the user ever visits, because the package always says chrome.
        val savedForChrome = credential(siteName = "Chrome", siteUrl = "https://chrome.google.com")
        val chromeOnGitHub = target("com.android.chrome", "github.com")

        assertFalse(AutofillMatching.matches(savedForChrome, chromeOnGitHub))
    }

    @Test
    fun `the host normaliser is the same one duplicate detection uses`() {
        // Not a restatement of CredentialMatchingTest: the point is that autofill inherits it, so
        // the two features cannot disagree about what counts as the same site.
        val saved = credential(siteUrl = "https://www.github.com/login?next=%2F")
        val target = target("com.android.chrome", "github.com")

        assertTrue(AutofillMatching.matches(saved, target))
    }

    @Test
    fun `subdomains stay distinct`() {
        // The restraint that keeps autofill from undoing what grouping is for.
        val prod = credential(siteName = "App", siteUrl = "https://prod.example.com")
        val onDev = target("com.android.chrome", "dev.example.com")

        assertFalse(AutofillMatching.matches(prod, onDev))
    }

    // ---- Falling back to the package name ---------------------------------------------------

    @Test
    fun `an app matches a credential whose URL is its reversed package`() {
        val gitHubApp = target("com.github.android")

        assertTrue(AutofillMatching.matches(credential(), gitHubApp))
    }

    @Test
    fun `an app matches a credential saved with no URL by its site name`() {
        // The common case in a real vault: people type a name and skip the URL.
        val noUrl = credential(siteName = "GitHub", siteUrl = null)
        val gitHubApp = target("com.github.android")

        assertTrue(AutofillMatching.matches(noUrl, gitHubApp))
    }

    @Test
    fun `the site name match ignores case but not spelling`() {
        val target = target("com.github.android")

        assertTrue(AutofillMatching.matches(credential("github", null), target))
        assertTrue(AutofillMatching.matches(credential("GITHUB", null), target))
        assertFalse(AutofillMatching.matches(credential("GitHub Enterprise", null), target))
    }

    @Test
    fun `a package with too few labels yields no host but still a brand`() {
        val odd = target("chrome")

        assertFalse(AutofillMatching.matches(credential(), odd))
        assertTrue(AutofillMatching.matches(credential("Chrome", null), odd))
    }

    // ---- The rule that matters most ---------------------------------------------------------

    @Test
    fun `an unrecognised app is offered nothing at all`() {
        // The matcher itself never softens: an unknown caller gets an empty list. The service
        // layer turns that emptiness into a labelled "we do not recognise this app" list, which
        // is a decision made where there is a header to warn on -- not here.
        val stranger = target("com.unknown.app")

        assertFalse(AutofillMatching.matches(credential(), stranger))
        assertEquals(emptyList<Credential>(), AutofillMatching.filter(listOf(credential()), stranger))
    }

    @Test
    fun `blank never matches blank`() {
        val anonymous = credential(siteName = "", siteUrl = null)
        val target = target("com.github.android")

        assertFalse(AutofillMatching.matches(anonymous, target))
    }

    @Test
    fun `an empty web domain falls back to the package rather than matching everything`() {
        // Browsers do send an empty string here for a page that has no domain, such as a local
        // file, and treating "" as a wildcard host would offer the whole vault to it.
        val emptyDomain = target("com.github.android", "")

        assertTrue(AutofillMatching.matches(credential(), emptyDomain))
        assertFalse(AutofillMatching.matches(credential("Gmail", "https://mail.google.com"), emptyDomain))
    }

    @Test
    fun `filter keeps only what matches and preserves order`() {
        val gitHub = credential(siteName = "GitHub", siteUrl = "https://github.com").copy(id = 1)
        val gmail = credential(siteName = "Gmail", siteUrl = "https://mail.google.com").copy(id = 2)
        val gitHubWork = credential(siteName = "GitHub", siteUrl = "https://github.com").copy(id = 3)
        val target = target("com.android.chrome", "github.com")

        assertEquals(
            listOf(1L, 3L),
            AutofillMatching.filter(listOf(gitHub, gmail, gitHubWork), target).map { it.id },
        )
    }
}
