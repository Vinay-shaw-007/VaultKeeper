package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit test. */
class RevealCredentialUseCaseTest {

    private val repository = FakeCredentialRepository().apply {
        stored.value = listOf(
            Credential(id = 1, siteName = "GitHub", username = "alice", password = "hunter2"),
            Credential(id = 2, siteName = "Bank", username = "alice", password = "swordfish"),
        )
    }
    private val revealCredential = RevealCredentialUseCase(repository)

    @Test
    fun `it opens the one credential asked for`() = runTest {
        assertEquals("swordfish", revealCredential(2)?.password)
        assertEquals(listOf(2L), repository.opened)
    }

    @Test
    fun `a password that cannot be decrypted is a null and not a crash`() = runTest {
        repository.unreadable += 1

        assertNull(revealCredential(1))
        assertEquals("swordfish", revealCredential(2)?.password)
    }

    @Test
    fun `a credential that is gone is a null`() = runTest {
        assertNull(revealCredential(99))
    }
}
