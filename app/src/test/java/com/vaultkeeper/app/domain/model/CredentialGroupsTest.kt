package com.vaultkeeper.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The rules that stop one group from becoming four spellings of itself.
 *
 * Cheap to test and worth testing precisely, because every failure here is silent: the vault still
 * works, the credentials are all still there, and the list simply grows a second header that looks
 * identical to the first.
 */
class CredentialGroupsTest {

    @Test
    fun `blank input of every shape becomes null`() {
        assertNull(CredentialGroups.normalise(null))
        assertNull(CredentialGroups.normalise(""))
        assertNull(CredentialGroups.normalise("   "))
    }

    @Test
    fun `surrounding and repeated whitespace is removed`() {
        assertEquals("Production", CredentialGroups.normalise("  Production  "))
        assertEquals("Client A", CredentialGroups.normalise("Client    A"))
    }

    @Test
    fun `casing is preserved when the group is new`() {
        assertEquals("STAGING", CredentialGroups.canonicalise("STAGING", listOf("Production")))
    }

    @Test
    fun `a name differing only in case joins the existing group`() {
        val existing = listOf("Production", "Development")

        assertEquals("Production", CredentialGroups.canonicalise("production", existing))
        assertEquals("Production", CredentialGroups.canonicalise("PRODUCTION", existing))
        assertEquals("Development", CredentialGroups.canonicalise("  development ", existing))
    }

    @Test
    fun `a name that differs by more than case stays its own group`() {
        // "Prod" is not "Production": collapsing near-misses would be guessing at intent, and the
        // guess is unrecoverable -- the user cannot see that two groups were silently merged.
        assertEquals("Prod", CredentialGroups.canonicalise("Prod", listOf("Production")))
    }

    @Test
    fun `blank input canonicalises to no group even when groups exist`() {
        assertNull(CredentialGroups.canonicalise("   ", listOf("Production")))
    }
}
