package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.export.InMemoryDocumentStore
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.security.export.AesGcmVaultExportCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The feature's actual promise: a file this app writes is a file this app can read back.
 *
 * LEARN: Neither of the other two suites proves this. AesGcmVaultExportCodecTest round-trips the
 * codec in isolation, and VaultBackupViewModelTest fakes the codec so it can test the
 * re-authentication gate quickly -- so the seam *between* them, where the use-cases wire a real
 * codec to a real repository and a document store, is exercised nowhere else. That seam is where a
 * mistake would be worst: it would not fail at export time, when the user is watching, but months
 * later on a new phone when the file is the only copy left.
 *
 * This is the one test that pays the real 600,000-round KDF cost, twice. It is worth the couple of
 * seconds precisely because the parameters it exercises are the shipping ones.
 */
class VaultExportRoundTripTest {

    private val repository = FakeCredentialRepository()
    private val documents = InMemoryDocumentStore()
    private val codec = AesGcmVaultExportCodec()

    private val export =
        ExportVaultUseCase(repository, codec, documents, Dispatchers.Unconfined)
    private val import =
        ImportVaultUseCase(repository, codec, documents, Dispatchers.Unconfined)

    @Test
    fun `a vault survives export and import intact`() = runTest {
        repository.stored.value = listOf(
            credential(1, "GitHub", "https://github.com", "alice", "correct horse battery staple"),
            credential(2, "Bank", null, "alice@example.com", "p@ssw0rd with spaces & symbols"),
            credential(3, "Émoji", "https://example.test", "béatrice", "sénha–🔐–значение"),
        )

        val exported = export(URI, PASSPHRASE.toCharArray())
        assertEquals(ExportResult.Exported(3), exported)

        // A second device would start with an empty vault; emptying this one models that without
        // needing a second database.
        repository.stored.value = emptyList()

        val imported = import(URI, PASSPHRASE.toCharArray())

        assertEquals(ImportResult.Imported(3), imported)
        val restored = repository.stored.value.sortedBy { it.siteName }
        assertEquals(3, restored.size)
        assertEquals("Bank", restored[0].siteName)
        assertEquals(null, restored[0].siteUrl)
        assertEquals("p@ssw0rd with spaces & symbols", restored[0].password)
        assertEquals("GitHub", restored[1].siteName)
        assertEquals("correct horse battery staple", restored[1].password)
        // Non-ASCII in the data as well as in the passphrase.
        assertEquals("Émoji", restored[2].siteName)
        assertEquals("béatrice", restored[2].username)
        assertEquals("sénha–🔐–значение", restored[2].password)
        // Timestamps carried; ids reassigned by the importing device.
        assertEquals(1_000L, restored[1].createdAtEpochMillis)
        assertTrue("Imported rows must get fresh ids", restored.all { it.id != 0L })
    }

    @Test
    fun `a wrong passphrase at import leaves the vault untouched`() = runTest {
        repository.stored.value = listOf(credential(1, "GitHub", null, "alice", "secret"))
        export(URI, PASSPHRASE.toCharArray())
        val before = repository.stored.value

        val result = import(URI, "the wrong passphrase entirely".toCharArray())

        assertEquals(ImportResult.WrongPassphrase, result)
        assertEquals(before, repository.stored.value)
    }

    @Test
    fun `importing the same file twice duplicates rather than overwrites`() = runTest {
        // The documented merge semantics, pinned. Importing twice is a mistake a user can see and
        // undo; the alternative -- a restore that wipes first -- is one they cannot.
        repository.stored.value = listOf(credential(1, "GitHub", null, "alice", "secret"))
        export(URI, PASSPHRASE.toCharArray())

        import(URI, PASSPHRASE.toCharArray())
        import(URI, PASSPHRASE.toCharArray())

        assertEquals(3, repository.stored.value.size)
    }

    @Test
    fun `an export refuses a passphrase below the minimum`() = runTest {
        repository.stored.value = listOf(credential(1, "GitHub", null, "alice", "secret"))

        val result = export(URI, "1234".toCharArray())

        // The backstop behind the UI check: no file is written at all.
        assertEquals(ExportResult.PassphraseTooShort, result)
        assertTrue(documents.files.isEmpty())
    }

    private fun credential(
        id: Long,
        siteName: String,
        siteUrl: String?,
        username: String,
        password: String,
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = siteUrl,
        username = username,
        password = password,
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 2_000L,
    )

    private companion object {
        const val URI = "content://test/vault.vkx"
        const val PASSPHRASE = "a genuinely long export passphrase"
    }
}
