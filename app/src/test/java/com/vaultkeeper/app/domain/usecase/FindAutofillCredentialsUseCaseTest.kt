package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeAutofillLinkRepository
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: the use-case's own contract, over the matching rules tested next door. */
class FindAutofillCredentialsUseCaseTest {

    private val repository = FakeCredentialRepository()
    private val links = FakeAutofillLinkRepository()
    private val findAutofillCredentials = FindAutofillCredentialsUseCase(repository, links)

    private fun target(packageName: String) =
        AutofillTarget.identify(packageName, claimedDomain = null, browsers = { false }, signers = { listOf("signer") })

    private fun credential(
        id: Long,
        siteName: String,
        username: String,
        updatedAt: Long,
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = "https://github.com",
        username = username,
        password = "secret-$id",
        updatedAtEpochMillis = updatedAt,
    )

    @Test
    fun `two accounts on one site come back most recently used first`() = runTest {
        // The ordering exists for exactly this case, which grouping and duplicate detection both
        // treat as legitimate: one site, two real accounts.
        repository.stored.value = listOf(
            credential(1, "GitHub", "alice", updatedAt = 1_000),
            credential(2, "GitHub", "bob", updatedAt = 9_000),
        )

        val result = findAutofillCredentials(target("com.github.android"))

        assertEquals(listOf(2L, 1L), result.map { it.id })
    }

    @Test
    fun `an unrecognised caller gets an empty list rather than the vault`() = runTest {
        repository.stored.value = listOf(credential(1, "GitHub", "alice", updatedAt = 1_000))

        val result = findAutofillCredentials(target("com.unknown.app"))

        assertTrue(result.isEmpty())
    }

    @Test
    fun `a remembered login is offered where nothing else would find it`() = runTest {
        repository.stored.value = listOf(credential(1, "GitHub", "alice", updatedAt = 1_000))
        val stranger = target("com.unknown.app")
        links.add(1, checkNotNull(AutofillLink.to(stranger, "Unknown")))

        assertEquals(listOf(1L), findAutofillCredentials(stranger).map { it.id })
    }

    @Test
    fun `a remembered login comes before a newer one that only matches by name`() = runTest {
        repository.stored.value = listOf(
            credential(1, "GitHub", "alice", updatedAt = 1_000),
            credential(2, "GitHub", "bob", updatedAt = 9_000),
        )
        val gitHub = target("com.github.android")
        links.add(1, checkNotNull(AutofillLink.to(gitHub, "GitHub")))

        assertEquals(listOf(1L, 2L), findAutofillCredentials(gitHub).map { it.id })
    }

    @Test
    fun `an empty vault is not an error`() = runTest {
        val result = findAutofillCredentials(target("com.github.android"))

        assertTrue(result.isEmpty())
    }
}
