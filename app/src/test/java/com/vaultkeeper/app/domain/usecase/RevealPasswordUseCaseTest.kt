package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit test. */
class RevealPasswordUseCaseTest {

    private val repository = FakeCredentialRepository().apply {
        stored.value = listOf(
            Credential(id = 1, siteName = "GitHub", username = "alice", password = "hunter2"),
            Credential(id = 2, siteName = "Bank", username = "alice", password = "swordfish"),
        )
    }
    private val revealPassword = RevealPasswordUseCase(repository)

    @Test
    fun `it opens the one password asked for`() = runTest {
        assertEquals("swordfish", revealPassword(2))
        assertEquals(listOf(2L), repository.opened)
    }

    @Test
    fun `a password that cannot be decrypted is a null and not a crash`() = runTest {
        repository.unreadable += 1

        assertNull(revealPassword(1))
        assertEquals("swordfish", revealPassword(2))
    }

    @Test
    fun `a credential that is gone is a null`() = runTest {
        assertNull(revealPassword(99))
    }
}
