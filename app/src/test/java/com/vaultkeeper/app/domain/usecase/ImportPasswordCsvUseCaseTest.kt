package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.export.InMemoryDocumentStore
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.totp.TotpKey
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: what happens to a vault when somebody else's CSV is brought into it. */
class ImportPasswordCsvUseCaseTest {

    private val repository = FakeCredentialRepository()
    private val groups = FakeGroupRepository()
    private val documents = InMemoryDocumentStore()

    private fun TestScope.importCsv() =
        ImportPasswordCsvUseCase(repository, groups, documents, StandardTestDispatcher(testScheduler))

    private fun file(text: String) = "content://file".also { documents.files[it] = text.toByteArray() }

    private val gitHub = Credential(
        id = 100,
        siteName = "My GitHub",
        siteUrl = "https://github.com",
        username = "Alice",
        password = "hunter2",
    )

    @Test
    fun `checking a file counts what is in it and stores nothing`() = runTest {
        val check = importCsv().check(
            file("url,username,password,totp\nhttps://a.com,x,y,\nhttps://b.com,x,y,?\nhttps://c.com,x,,\n"),
        )

        assertEquals(CsvCheck.Usable(logins = 2, withoutPassword = 1, unreadable = 0, withoutCodes = 1), check)
        assertTrue(repository.stored.value.isEmpty())
    }

    @Test
    fun `logins arrive with a date and in their groups`() = runTest {
        groups.create("work")
        val uri = file("folder,name,login_uri,login_username,login_password\nWork,GitHub,github.com,alice,hunter2\nHome,Wifi,,me,letmein")

        val result = importCsv()(uri)

        assertEquals(CsvImport.Done(added = 2), result)
        val stored = repository.stored.value
        // Filed into the group that was there, whatever its capitals.
        assertEquals(listOf("work", "Home"), stored.map { it.group?.name })
        assertEquals(2, groups.stored.value.size)
        assertTrue(stored.all { it.createdAtEpochMillis > 0 && it.updatedAtEpochMillis > 0 })
    }

    @Test
    fun `a login that is already there is skipped`() = runTest {
        repository.stored.value = listOf(gitHub)

        val result = importCsv()(file("url,username,password\nhttps://www.github.com/login,alice,hunter2"))

        assertEquals(CsvImport.Done(added = 0, alreadyThere = 1), result)
        assertEquals(listOf(gitHub), repository.stored.value)
    }

    @Test
    fun `importing the same file twice adds nothing the second time`() = runTest {
        val uri = file("url,username,password\nhttps://a.com,x,y\nhttps://b.com,x,z")

        importCsv()(uri)
        val second = importCsv()(uri)

        assertEquals(CsvImport.Done(added = 0, alreadyThere = 2), second)
        assertEquals(2, repository.stored.value.size)
    }

    @Test
    fun `a login that names no site is not added again either`() = runTest {
        val uri = file("name,url,username,password\n,,alice,hunter2")

        importCsv()(uri)

        assertEquals(CsvImport.Done(added = 0, alreadyThere = 1), importCsv()(uri))
        assertEquals(1, repository.stored.value.size)
    }

    @Test
    fun `two passwords that name no site are both kept, and not called the same login`() = runTest {
        importCsv()(file("name,url,username,password\n,,alice,hunter2"))

        val result = importCsv()(file("name,url,username,password\n,,alice,other"))

        assertEquals(CsvImport.Done(added = 1, besideAnother = 0), result)
        assertEquals(listOf("hunter2", "other"), repository.stored.value.map { it.password })
    }

    @Test
    fun `another password for the same login is kept beside it`() = runTest {
        repository.stored.value = listOf(gitHub)

        val result = importCsv()(file("url,username,password\nhttps://github.com,alice,other"))

        assertEquals(CsvImport.Done(added = 1, besideAnother = 1), result)
        assertEquals(listOf("hunter2", "other"), repository.stored.value.map { it.password })
    }

    @Test
    fun `a login that is there without its note and code is given them`() = runTest {
        val tied = gitHub.copy(links = listOf(AutofillLink("com.app", "cert", webHost = "", label = "App")))
        repository.stored.value = listOf(tied)
        val text = "url,username,password,totp,note\nhttps://github.com,alice,hunter2,$KEY,codes"

        assertEquals(CsvImport.Done(added = 0, completed = 1), importCsv()(file(text)))
        val stored = repository.stored.value.single()
        assertEquals("codes", stored.notes)
        assertEquals(TotpKey(KEY), stored.totp)
        // Everything the user had set stays.
        assertEquals("My GitHub", stored.siteName)
        assertEquals("Alice", stored.username)

        // And once it has them, it is a copy like any other.
        assertEquals(CsvImport.Done(added = 0, alreadyThere = 1), importCsv()(file(text)))
    }

    @Test
    fun `a note that differs is kept beside the one that is there`() = runTest {
        repository.stored.value = listOf(gitHub.copy(notes = "mine"))

        val result = importCsv()(file("url,username,password,note\nhttps://github.com,alice,hunter2,theirs"))

        assertEquals(CsvImport.Done(added = 1, besideAnother = 1), result)
        assertEquals(listOf("mine", "theirs"), repository.stored.value.map { it.notes })
    }

    @Test
    fun `notes that cannot be read are not written over`() = runTest {
        repository.stored.value = listOf(gitHub.copy(notes = "sealed"))
        repository.unreadableExtras[gitHub.id] = setOf(CredentialField.NOTES)

        // The code can be added without touching the note, and a note cannot be compared with it.
        importCsv()(file("url,username,password,totp\nhttps://github.com,alice,hunter2,$KEY"))
        importCsv()(file("url,username,password,note\nhttps://github.com,alice,hunter2,theirs"))

        assertEquals(listOf("sealed", "theirs"), repository.stored.value.map { it.notes })
        assertEquals(TotpKey(KEY), repository.stored.value.first().totp)
    }

    @Test
    fun `two rows for one login can each bring what the other lacks`() = runTest {
        repository.stored.value = listOf(gitHub)

        val result = importCsv()(
            file(
                "url,username,password,totp,note\n" +
                    "https://github.com,alice,hunter2,$KEY,\nhttps://github.com,alice,hunter2,,codes",
            ),
        )

        assertEquals(CsvImport.Done(added = 0, completed = 1), result)
        assertEquals("codes", repository.stored.value.single().notes)
        assertEquals(TotpKey(KEY), repository.stored.value.single().totp)
    }

    @Test
    fun `an entry that will not decrypt is not mistaken for a copy`() = runTest {
        repository.stored.value = listOf(gitHub)
        repository.unreadable += gitHub.id

        importCsv()(file("url,username,password\nhttps://github.com,alice,hunter2"))

        assertEquals(2, repository.stored.value.size)
    }

    @Test
    fun `only entries that might be the same are opened`() = runTest {
        repository.stored.value = listOf(gitHub, gitHub.copy(id = 101, siteName = "Bank", siteUrl = null))

        importCsv()(file("url,username,password\nhttps://github.com,alice,x\nhttps://a.com,bob,y"))

        assertEquals(listOf(100L), repository.opened)
    }

    @Test
    fun `progress only goes up and ends at the end`() = runTest {
        repository.stored.value = listOf(gitHub)
        val seen = mutableListOf<Float>()

        importCsv()(file("url,username,password\nhttps://github.com,alice,x\nhttps://a.com,bob,y")) { seen += it }

        assertEquals(seen.sorted(), seen)
        assertEquals(1f, seen.last())
    }

    @Test
    fun `a file that is not UTF-8 is refused and not guessed at`() = runTest {
        documents.files["x"] = "url,username,password\nhttps://a.com,x,caf".toByteArray() + 0xE9.toByte()

        assertTrue(importCsv().check("x") is CsvCheck.Unusable)
        assertTrue(importCsv()("x") is CsvImport.Failed)
        assertTrue(repository.stored.value.isEmpty())
    }

    @Test
    fun `a file that cannot be opened, or holds no passwords, says so`() = runTest {
        assertTrue(importCsv().check("missing") is CsvCheck.Unusable)
        assertTrue(importCsv().check(file("url,username,password\nhttps://a.com,x,")) is CsvCheck.Unusable)
    }

    @Test
    fun `deleting the file`() = runTest {
        val uri = file("url,username,password\nhttps://a.com,x,y")

        assertTrue(importCsv().deleteFile(uri))
        assertTrue(documents.files.isEmpty())
        assertFalse(importCsv().deleteFile(uri))
    }

    private companion object {
        const val KEY = "JBSWY3DPEHPK3PXP"
    }
}
