package com.vaultkeeper.app.domain.password

import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test, with a stand-in for the library that judges strength. */
class PasswordAuditTest {

    private val repository = FakeCredentialRepository()
    private val asked = mutableListOf<List<String>>()
    private var strength = object : PasswordStrength {
        override fun isWeak(password: String, about: List<String>): Boolean {
            asked += about
            return password.startsWith("weak")
        }
    } as PasswordStrength

    private fun TestScope.audit() =
        PasswordAudit(repository, { p, about -> strength.isWeak(p, about) }, StandardTestDispatcher(testScheduler))

    private suspend fun PasswordAudit.checkAll() = check(repository.getSummaries())

    private fun login(id: Long, password: String, site: String = "Site $id", updatedAt: Long = 1) = Credential(
        id = id,
        siteName = site,
        username = "alice",
        password = password,
        updatedAtEpochMillis = updatedAt,
    )

    @Test
    fun `it finds passwords used more than once, the most used first`() = runTest {
        repository.stored.value = listOf(
            login(1, "a"), login(2, "b"), login(3, "b"), login(4, "c"), login(5, "a"), login(6, "a"),
        )

        val report = audit().checkAll()

        assertEquals(listOf(listOf(1L, 5L, 6L), listOf(2L, 3L)), report.reused.map { group -> group.map { it.id } })
        assertEquals(6, report.checked)
        assertFalse(report.clean)
    }

    @Test
    fun `one account stored twice is not reuse, until another site joins it`() = runTest {
        repository.stored.value = listOf(login(1, "a", site = "GitHub"), login(2, "a", site = "github"))
        assertTrue(audit().checkAll().clean)

        repository.stored.value += login(3, "a", site = "Bank")
        assertEquals(3, audit().checkAll().reused.single().size)
    }

    @Test
    fun `weak passwords are judged with the login they belong to in mind`() = runTest {
        repository.stored.value = listOf(
            login(1, "weak1").copy(siteUrl = "https://www.example.com/login"),
            login(2, "fine"),
        )

        assertEquals(listOf(1L), audit().checkAll().weak.map { it.id })
        assertEquals(listOf("alice", "Site 1", "example.com"), asked.first())
    }

    @Test
    fun `an unreadable password is listed as that and nothing else`() = runTest {
        repository.stored.value = listOf(login(1, "weak"), login(2, "weak"))
        repository.unreadable += listOf(1L, 2L)

        val report = audit().checkAll()

        assertEquals(listOf(1L, 2L), report.unreadable.map { it.id })
        assertTrue(report.reused.isEmpty() && report.weak.isEmpty())
        assertEquals(0, report.checked)
    }

    @Test
    fun `without the word lists reuse is still found and strength is not claimed`() = runTest {
        strength = PasswordStrength { _, _ -> throw StrengthUnavailable(IllegalStateException()) }
        repository.stored.value = listOf(login(1, "a"), login(2, "a"))

        val report = audit().checkAll()

        assertEquals(1, report.reused.size)
        assertFalse(report.strengthChecked)
        // Two different ones would otherwise be reported as nothing wrong.
        repository.stored.value = listOf(login(1, "a"), login(2, "b"))
        assertFalse(audit().checkAll().clean)
    }

    @Test
    fun `a second check opens only what changed`() = runTest {
        repository.stored.value = List(20) { login(it + 1L, "a") }
        val audit = audit()
        audit.checkAll()
        repository.opened.clear()

        repository.stored.value = repository.stored.value.map {
            if (it.id == 7L) it.copy(password = "new", updatedAtEpochMillis = 2) else it
        }

        assertEquals(19, audit.checkAll().reused.single().size)
        assertEquals(listOf(7L), repository.opened)
    }

    @Test
    fun `after forgetting, everything is read again`() = runTest {
        repository.stored.value = listOf(login(1, "a"), login(2, "b"))
        val audit = audit()
        audit.checkAll()
        repository.opened.clear()

        audit.forget()
        audit.checkAll()

        assertEquals(listOf(1L, 2L), repository.opened)
    }

    @Test
    fun `progress goes up to the end`() = runTest {
        repository.stored.value = List(4) { login(it + 1L, "a") }
        val seen = mutableListOf<Float>()

        audit().check(repository.getSummaries()) { seen += it }

        assertEquals(listOf(0.25f, 0.5f, 0.75f, 1f), seen)
    }
}
