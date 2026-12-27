package com.vaultkeeper.app.domain.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: what a remembered login is tied to, and what it must not be fooled by. */
class AutofillLinkTest {

    private val browsers = BrowserVerifier { it == "com.android.chrome" || it == "org.mozilla.firefox" }

    private fun target(
        packageName: String,
        site: String? = null,
        vararg certificates: String = arrayOf("bank-key"),
    ) = AutofillTarget.identify(packageName, site, browsers) { certificates.toList() }

    private fun linkTo(target: AutofillTarget) = checkNotNull(AutofillLink.to(target, "My Bank"))

    @Test
    fun `an app is recognised again`() {
        val link = linkTo(target("com.bank"))

        assertEquals("My Bank", link.label)
        assertTrue(link.leadsTo(target("com.bank")))
        assertFalse(link.leadsTo(target("com.other")))
    }

    @Test
    fun `another app that has taken the same package name is not it`() {
        val link = linkTo(target("com.bank"))

        assertFalse(link.leadsTo(target("com.bank", null, "somebody-else")))
    }

    @Test
    fun `an app that has moved to a new signing key is still it`() {
        val link = linkTo(target("com.bank", null, "old-key"))

        assertTrue(link.leadsTo(target("com.bank", null, "new-key", "old-key")))
    }

    @Test
    fun `an app that Android hides goes by its package name`() {
        // Which is how it is while a login is being saved from it.
        val hidden = target("com.bank", null, *emptyArray())
        val link = checkNotNull(AutofillLink.to(hidden, appName = null))

        assertEquals("com.bank", link.label)
        assertEquals("", link.certificate)
        assertTrue(link.leadsTo(target("com.bank")))
        assertFalse(link.leadsTo(target("com.other")))
        // And a login remembered for it earlier is still found while it is hidden.
        assertTrue(linkTo(target("com.bank")).leadsTo(hidden))
    }

    @Test
    fun `a website is the same site in every browser`() {
        val link = linkTo(target("com.android.chrome", "www.bank.com", "google"))

        assertTrue(link.isWebsite)
        assertEquals("bank.com", link.label)
        assertTrue(link.leadsTo(target("org.mozilla.firefox", "bank.com", "mozilla")))
        assertFalse(link.leadsTo(target("org.mozilla.firefox", "login.bank.com", "mozilla")))
    }

    @Test
    fun `a site remembered in a browser is not given to an app that says it is showing it`() {
        val link = linkTo(target("com.android.chrome", "bank.com", "google"))

        assertFalse(link.leadsTo(target("com.free.wallpapers", "bank.com", "anybody")))
    }

    @Test
    fun `an app that names a site is remembered for that site alone`() {
        // A small browser nobody has heard of. Remembering one login for all of it would offer that
        // login on every page it opens.
        val link = linkTo(target("com.tiny.browser", "bank.com", "tiny"))

        assertTrue(link.leadsTo(target("com.tiny.browser", "bank.com", "tiny")))
        assertFalse(link.leadsTo(target("com.tiny.browser", "shop.com", "tiny")))
        assertFalse(link.leadsTo(target("com.tiny.browser", null, "tiny")))
    }

    @Test
    fun `a browser with no site on the screen is not a place`() {
        assertNull(AutofillLink.to(target("com.android.chrome", null, "google"), "Chrome"))
    }
}
