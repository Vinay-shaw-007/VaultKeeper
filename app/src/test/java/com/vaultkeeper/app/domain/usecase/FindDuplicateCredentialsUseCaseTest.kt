package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The use-case around the rule: which rows are even considered, and in what order they come back.
 *
 * CredentialMatchingTest covers whether two credentials match. What is asserted here is the part
 * that only makes sense against a vault -- the username pre-filter, the self-exclusion that makes
 * this safe to call while editing, and the ranking the dialog depends on to show the most
 * convincing match first.
 */
class FindDuplicateCredentialsUseCaseTest {

    private val repository = FakeCredentialRepository()
    private val findDuplicates = FindDuplicateCredentialsUseCase(repository)

    private fun credential(
        id: Long,
        siteName: String = "GitHub",
        siteUrl: String? = "https://github.com",
        username: String = "alice@example.com",
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = siteUrl,
        username = username,
        password = "pw-$id",
        updatedAtEpochMillis = id * 100,
    )

    @Test
    fun `a matching name and username is reported`() = runTest {
        repository.stored.value = listOf(credential(id = 1, siteUrl = null))

        val matches = findDuplicates(credential(id = Credential.NO_ID, siteUrl = null))

        assertEquals(1, matches.size)
        assertEquals(1L, matches.single().existing.id)
    }

    @Test
    fun `rows under another username are never fetched into the comparison`() = runTest {
        repository.stored.value = listOf(credential(id = 1, username = "bob@example.com"))

        assertTrue(findDuplicates(credential(id = Credential.NO_ID)).isEmpty())
    }

    @Test
    fun `a blank username matches nothing rather than everything`() = runTest {
        repository.stored.value = listOf(credential(id = 1))

        assertTrue(findDuplicates(credential(id = Credential.NO_ID, username = "  ")).isEmpty())
    }

    @Test
    fun `the credential being edited is never a duplicate of itself`() = runTest {
        repository.stored.value = listOf(credential(id = 1))

        // Without the id exclusion every edit would open this dialog against its own row.
        assertTrue(findDuplicates(credential(id = 1)).isEmpty())
    }

    @Test
    fun `matches are ranked by how much of them matched`() = runTest {
        repository.stored.value = listOf(
            // Name only.
            credential(id = 1, siteName = "GitHub", siteUrl = "https://elsewhere.example"),
            // Both name and host.
            credential(id = 2, siteName = "GitHub", siteUrl = "https://www.github.com/x"),
            // Host only.
            credential(id = 3, siteName = "Code host", siteUrl = "https://github.com"),
        )

        val matches = findDuplicates(credential(id = Credential.NO_ID))

        // Two criteria first; then the host-only match ahead of the name-only one, because a shared
        // host is a fact about the site and a shared name is whatever somebody typed.
        assertEquals(listOf(2L, 3L, 1L), matches.map { it.existing.id })
        assertEquals(2, matches.first().strength)
    }
}
