package com.vaultkeeper.app.domain.usecase

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.backup.FakeBackupLog
import com.vaultkeeper.app.domain.export.InMemoryDocumentStore
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.repository.FakeCredentialRepository
import com.vaultkeeper.app.domain.repository.FakeGroupRepository
import com.vaultkeeper.app.domain.totp.TotpKey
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
    private val groups = FakeGroupRepository()
    private val documents = InMemoryDocumentStore()
    private val codec = AesGcmVaultExportCodec()
    private val backupLog = FakeBackupLog()

    private val exportVault =
        ExportVaultUseCase(repository, groups, codec, documents, backupLog, Dispatchers.Unconfined)
    private val import =
        ImportVaultUseCase(repository, groups, codec, documents, backupLog, Dispatchers.Unconfined)

    /** Seal, then write: the two halves the file picker sits between. */
    private suspend fun export(passphrase: String): ExportResult {
        val sealed = exportVault.seal(passphrase.toCharArray()) as SealResult.Sealed
        return exportVault.write(URI, sealed.vault)
    }

    @Test
    fun `a vault survives export and import intact`() = runTest {
        repository.stored.value = listOf(
            credential(1, "GitHub", "https://github.com", "alice", "correct horse battery staple"),
            credential(2, "Bank", null, "alice@example.com", "p@ssw0rd with spaces & symbols"),
            credential(3, "Émoji", "https://example.test", "béatrice", "sénha–🔐–значение").copy(
                notes = "Recovery codes:\n1234-5678\nвторой",
                totp = TotpKey("JBSWY3DPEHPK3PXP", TotpKey.Algorithm.SHA256, digits = 8, periodSeconds = 60),
            ),
        )

        val exported = export(PASSPHRASE)
        assertEquals(ExportResult.Exported(3, leftOut = emptyList()), exported)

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
        export(PASSPHRASE)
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
        export(PASSPHRASE)

        import(URI, PASSPHRASE.toCharArray())
        import(URI, PASSPHRASE.toCharArray())

        assertEquals(3, repository.stored.value.size)
    }

    @Test
    fun `an export refuses a passphrase below the minimum`() = runTest {
        repository.stored.value = listOf(credential(1, "GitHub", null, "alice", "secret"))

        // The backstop behind the UI check: there is nothing sealed, so nothing can be written.
        assertEquals(SealResult.PassphraseTooShort, exportVault.seal("1234".toCharArray()))
    }


    @Test
    fun `groups survive the round trip, including one with nothing in it`() = runTest {
        val work = CredentialGroup(id = 4, name = "Work")
        groups.stored.value = listOf(work, CredentialGroup(id = 5, name = "Archive"))
        repository.stored.value = listOf(
            credential(1, "Mail", null, "alice", "pw").copy(group = work),
            credential(2, "Loose", null, "bob", "pw"),
        )

        assertEquals(ExportResult.Exported(2, leftOut = emptyList()), export(PASSPHRASE))

        // A fresh device: no credentials and no groups at all.
        repository.stored.value = emptyList()
        groups.stored.value = emptyList()

        assertEquals(ImportResult.Imported(2), import(URI, PASSPHRASE.toCharArray()))

        // Archive held nothing, and a backup that drops it has not restored the vault the user had.
        assertEquals(listOf("Archive", "Work"), groups.stored.value.map { it.name })

        val restored = repository.stored.value.associateBy { it.siteName }
        assertEquals("Work", restored.getValue("Mail").group?.name)
        // Resolved to a real row on this device, not carried over from the file.
        assertTrue("an imported group must have a local id", restored.getValue("Mail").group!!.id != 0L)
        assertEquals(null, restored.getValue("Loose").group)
    }

    @Test
    fun `the places a login is remembered for survive the round trip`() = runTest {
        val app = AutofillLink("com.bank.app", "certificate", webHost = "", label = "My Bank")
        val site = AutofillLink("", "", webHost = "bank.com", label = "bank.com")
        repository.stored.value = listOf(credential(1, "Bank", null, "alice", "pw").copy(links = listOf(app, site)))
        export(PASSPHRASE)
        repository.stored.value = emptyList()

        import(URI, PASSPHRASE.toCharArray())

        assertEquals(listOf(app, site), repository.stored.value.single().links)
    }

    @Test
    fun `importing into a vault that already has the group reuses it`() = runTest {
        groups.stored.value = listOf(CredentialGroup(id = 4, name = "Work"))
        repository.stored.value = listOf(
            credential(1, "Mail", null, "alice", "pw")
                .copy(group = CredentialGroup(id = 4, name = "Work")),
        )
        export(PASSPHRASE)
        repository.stored.value = emptyList()

        // Renamed to a different case in between, which is what a second device would plausibly
        // have typed. Matching by name, case-insensitively, is what stops the import forking a
        // second group that renders identically to the first.
        groups.stored.value = listOf(CredentialGroup(id = 9, name = "work"))

        import(URI, PASSPHRASE.toCharArray())

        assertEquals(1, groups.stored.value.size)
        assertEquals(9L, repository.stored.value.single().group?.id)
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
