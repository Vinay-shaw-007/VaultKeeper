package com.vaultkeeper.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The duplicate rule, pinned at the level where it is actually decided.
 *
 * Everything here is plain Kotlin over two data classes -- no Android, no database, no coroutines --
 * which is the point of putting the rule in `domain`: the questions "is www.github.com the same
 * site as github.com" and "is dev.example.com the same site as prod.example.com" get answered once,
 * in a test that runs on every build, rather than three times across the screens that ask them.
 */
class CredentialMatchingTest {

    private fun credential(
        id: Long = 1L,
        siteName: String = "GitHub",
        siteUrl: String? = "https://github.com",
        username: String = "alice@example.com",
        password: String = "pw",
        group: CredentialGroup? = null,
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = siteUrl,
        username = username,
        password = password,
        group = group,
    )

    @Test
    fun `the scheme, path, port and www prefix are not part of the host`() {
        assertEquals("github.com", CredentialMatching.host("https://www.github.com/login?a=b"))
        assertEquals("github.com", CredentialMatching.host("http://github.com:8443/x"))
        assertEquals("github.com", CredentialMatching.host("github.com"))
        assertEquals("github.com", CredentialMatching.host("  HTTPS://GitHub.com/  "))
        assertEquals("github.com", CredentialMatching.host("https://user:pw@github.com/repo"))
    }

    @Test
    fun `an at sign in the path is not mistaken for credentials`() {
        assertEquals("example.com", CredentialMatching.host("https://example.com/users/a@b"))
    }

    @Test
    fun `a blank or unusable URL has no host`() {
        assertNull(CredentialMatching.host(null))
        assertNull(CredentialMatching.host("   "))
        assertNull(CredentialMatching.host("https://"))
    }

    @Test
    fun `subdomains are kept, so environments stay distinct`() {
        // The single most important assertion in this file: over-normalising here would collapse
        // exactly the pairs the grouping feature exists to keep apart.
        assertEquals("dev.example.com", CredentialMatching.host("https://dev.example.com"))
        assertFalse(
            CredentialMatching.isDuplicate(
                credential(siteName = "", siteUrl = "https://dev.example.com"),
                credential(id = 2, siteName = "", siteUrl = "https://prod.example.com"),
            ),
        )
    }

    @Test
    fun `a shared username plus a shared site name is a duplicate`() {
        val match = CredentialMatching.describeMatch(
            credential(siteUrl = null),
            credential(id = 2, siteUrl = null),
        )

        assertTrue(match!!.matchedOnSiteName)
        assertFalse(match.matchedOnHost)
    }

    @Test
    fun `a shared username plus a shared host is a duplicate even under different names`() {
        val match = CredentialMatching.describeMatch(
            credential(siteName = "GitHub"),
            credential(id = 2, siteName = "Work code host"),
        )

        assertFalse(match!!.matchedOnSiteName)
        assertTrue(match.matchedOnHost)
    }

    @Test
    fun `a different username is never a duplicate, however much else matches`() {
        // The normal case, not an edge case: a personal and a work account on the same site.
        assertNull(
            CredentialMatching.describeMatch(
                credential(username = "alice@example.com"),
                credential(id = 2, username = "alice@work.example.com"),
            ),
        )
    }

    @Test
    fun `usernames and names are compared case-insensitively and untrimmed`() {
        assertTrue(
            CredentialMatching.isDuplicate(
                credential(siteName = " github ", username = " ALICE@example.com "),
                credential(id = 2, siteName = "GitHub", username = "alice@example.com"),
            ),
        )
    }

    @Test
    fun `two entries with neither a name nor a URL are not duplicates`() {
        // Absence is not evidence of sameness: without this, every unnamed entry would collide
        // with every other one that happened to share a username.
        assertNull(
            CredentialMatching.describeMatch(
                credential(siteName = "", siteUrl = null),
                credential(id = 2, siteName = "", siteUrl = null),
            ),
        )
    }

    @Test
    fun `strength counts the criteria that fired`() {
        val both = CredentialMatching.describeMatch(credential(), credential(id = 2))
        val nameOnly = CredentialMatching.describeMatch(
            credential(siteUrl = null),
            credential(id = 2, siteUrl = null),
        )

        assertEquals(2, both!!.strength)
        assertEquals(1, nameOnly!!.strength)
    }

    @Test
    fun `changedFields reports exactly what an update would rewrite`() {
        val group = CredentialGroup(id = 1, name = "Production")
        val existing = credential(id = 2, password = "old", group = group)
        val candidate = credential(password = "new", group = group)

        assertEquals(
            setOf(CredentialField.PASSWORD),
            CredentialMatching.changedFields(candidate, StoredCredential.Readable(existing)),
        )
    }

    @Test
    fun `an identical candidate changes nothing`() {
        val existing = StoredCredential.Readable(credential(id = 2))

        assertTrue(CredentialMatching.changedFields(credential(), existing).isEmpty())
    }

    @Test
    fun `one group read two ways is still one group`() {
        // The picker counts what is in each group and the credential's own copy does not, so the
        // two are not equal, and the dialog used to claim that an update would change the group.
        val existing = credential(id = 2, group = CredentialGroup(id = 1, name = "Work"))
        val candidate = credential(group = CredentialGroup(id = 1, name = "Work", credentialCount = 4))

        assertTrue(
            CredentialMatching.changedFields(candidate, StoredCredential.Readable(existing)).isEmpty(),
        )
    }
}
