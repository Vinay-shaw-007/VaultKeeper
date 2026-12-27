package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.FakeCredentialDao
import com.vaultkeeper.app.data.local.FakeVaultTables
import com.vaultkeeper.app.data.local.OpenVault
import com.vaultkeeper.app.data.local.VaultConnection
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.totp.TotpKey
import com.vaultkeeper.app.security.EncryptedPayload
import com.vaultkeeper.app.security.FakeKeyProvider
import com.vaultkeeper.app.security.KeyProvider
import com.vaultkeeper.app.security.KeystoreManager
import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import javax.crypto.SecretKey

/**
 * JVM unit test. The DAO is faked and the Keystore is substituted, but the encryption under test
 * is the real KeystoreManager doing real AES-256-GCM -- SunJCE and AndroidKeyStore implement the
 * same AES/GCM/NoPadding contract, so what is exercised here is the production mapping code.
 */
class CredentialRepositoryImplTest {

    /** Notes the thread of every Keystore operation. Each one costs about 150 ms on a real phone. */
    private class RecordingKeyProvider : KeyProvider by FakeKeyProvider() {
        private val key = FakeKeyProvider().getOrCreateKey()
        val threads = mutableListOf<String>()

        override fun getOrCreateKey(): SecretKey {
            threads += Thread.currentThread().name
            return key
        }
    }

    private val dao = FakeCredentialDao()
    private val keyProvider = RecordingKeyProvider()
    private val session = VaultSession().apply { unlock(ByteArray(32)) }
    private val vault = VaultConnection(
        session = session,
        open = { OpenVault(FakeVaultTables(dao)) { } },
        scope = CoroutineScope(Dispatchers.Unconfined),
    )
    private val repository = repository(Dispatchers.Unconfined)

    private fun repository(dispatcher: CoroutineDispatcher) =
        CredentialRepositoryImpl(vault, KeystoreManager(keyProvider), dispatcher)

    private fun credential(
        id: Long = Credential.NO_ID,
        siteName: String = "GitHub",
        password: String = PLAINTEXT,
    ) = Credential(
        id = id,
        siteName = siteName,
        siteUrl = "https://${siteName.lowercase()}.example.com",
        username = "vinay@example.com",
        password = password,
        createdAtEpochMillis = 1_000L,
        updatedAtEpochMillis = 2_000L,
    )

    @Test
    fun `the plaintext password never reaches the DAO`() = runTest {
        repository.add(credential())

        val stored = dao.rows.value.single()
        assertNotEquals(PLAINTEXT, stored.encryptedPassword)
        assertFalse(stored.encryptedPassword.contains(PLAINTEXT))
        // Every other column is stored as-is; only the password is sealed.
        assertEquals("GitHub", stored.siteName)
        assertEquals("vinay@example.com", stored.username)
    }

    @Test
    fun `a stored credential round-trips back to its plaintext password`() = runTest {
        repository.add(credential())

        val loaded = requireNotNull(readable(repository.getById(1)))

        assertEquals(PLAINTEXT, loaded.password)
        assertEquals("GitHub", loaded.siteName)
        assertEquals("https://github.example.com", loaded.siteUrl)
        assertEquals(1_000L, loaded.createdAtEpochMillis)
        assertEquals(2_000L, loaded.updatedAtEpochMillis)
    }

    @Test
    fun `the same password encrypts differently every time it is written`() = runTest {
        repository.add(credential(siteName = "One"))
        repository.add(credential(siteName = "Two"))

        val ciphertexts = dao.rows.value.map { it.encryptedPassword }

        // A fresh IV per operation. Equal ciphertexts would let an observer of the database file
        // see which accounts share a password without decrypting anything.
        assertNotEquals(ciphertexts[0], ciphertexts[1])
        assertEquals(listOf(PLAINTEXT, PLAINTEXT), repository.getAll().map { readable(it)?.password })
    }

    @Test
    fun `getById decrypts and a missing id returns null`() = runTest {
        val id = repository.add(credential())

        assertEquals(PLAINTEXT, readable(repository.getById(id))?.password)
        assertNull(repository.getById(id + 999))
    }

    @Test
    fun `update replaces the stored row and re-encrypts the new password`() = runTest {
        val id = repository.add(credential())

        repository.update(credential(id = id, password = "rotated-password"))

        val stored = dao.rows.value.single()
        assertFalse(stored.encryptedPassword.contains("rotated-password"))
        assertEquals("rotated-password", readable(repository.getById(id))?.password)
    }

    @Test
    fun `search matches site name, url and username`() = runTest {
        repository.add(credential(siteName = "GitHub"))
        repository.add(credential(siteName = "Bank"))

        assertEquals(1, repository.search("github").first().size)
        // The username is shared by both rows and both urls end in example.com, so both match.
        assertEquals(2, repository.search("example.com").first().size)
        assertEquals(0, repository.search("nothing").first().size)
    }

    @Test
    fun `links go in with their credential and an update leaves them alone`() = runTest {
        val link = AutofillLink("com.app", "certificate", webHost = "", label = "App")
        repository.addAll(listOf(credential(siteName = "Other"), credential().copy(links = listOf(link))))
        val id = dao.rows.value.last().id

        // The id is only known once the row exists, so this is what the DAO has to put right.
        assertEquals(listOf(id), dao.links.map { it.credentialId })

        repository.update(credential(id = id, password = "changed"))

        val stored = repository.getById(id) as StoredCredential.Readable
        assertEquals("changed", stored.credential.password)
        assertEquals(listOf(link), stored.credential.links)
    }

    @Test
    fun `notes and the one-time code key are sealed, and say only that they are there`() = runTest {
        val id = repository.add(credential().copy(notes = "recovery 1234", totp = TOTP))

        val row = dao.rows.value.single()
        assertFalse(row.encryptedNotes!!.contains("recovery") || row.encryptedTotp!!.contains(TOTP.secret))
        val summary = repository.observeById(id).first()!!
        assertTrue(summary.hasNotes && summary.hasTotp)

        assertEquals(CredentialExtras("recovery 1234", TOTP), repository.getExtras(id))
        val loaded = readable(repository.getById(id))!!
        assertEquals("recovery 1234", loaded.notes)
        assertEquals(TOTP, loaded.totp)
    }

    @Test
    fun `an entry with neither stores neither and costs one decryption`() = runTest {
        val id = repository.add(credential().copy(notes = "  "))
        keyProvider.threads.clear()

        assertNull(dao.rows.value.single().encryptedNotes)
        repository.getById(id)
        repository.getExtras(id)

        assertEquals(1, keyProvider.threads.size)
    }

    @Test
    fun `asking for the password opens the password and nothing else`() = runTest {
        val id = repository.add(credential().copy(notes = "codes", totp = TOTP))
        keyProvider.threads.clear()

        assertEquals(PLAINTEXT, repository.getPassword(id))
        assertNull(repository.getPassword(id + 999))

        assertEquals(1, keyProvider.threads.size)
    }

    @Test
    fun `notes that will not open are reported, and an edit can leave them where they are`() = runTest {
        val id = repository.add(credential().copy(notes = "codes", totp = TOTP))
        val broken = dao.rows.value.single().encryptedNotes!!.flipLastByte()
        dao.rows.value = dao.rows.value.map { it.copy(encryptedNotes = broken) }

        val stored = repository.getById(id) as StoredCredential.Readable
        assertEquals(setOf(CredentialField.NOTES), stored.unreadable)
        assertEquals(TOTP, stored.credential.totp)

        repository.update(stored.credential.copy(password = "new"), keep = stored.unreadable)

        assertEquals("new", repository.getPassword(id))
        // The very same ciphertext, in case the reason it would not open goes away.
        assertEquals(broken, dao.rows.value.single().encryptedNotes)
        assertEquals(TOTP, repository.getExtras(id)?.totp)
    }

    @Test
    fun `an update takes notes and key out when they are cleared`() = runTest {
        val id = repository.add(credential().copy(notes = "codes", totp = TOTP))

        repository.update(credential(id = id))

        assertNull(dao.rows.value.single().encryptedNotes)
        assertNull(dao.rows.value.single().encryptedTotp)
    }

    @Test
    fun `adding many reports each one`() = runTest {
        val seen = mutableListOf<Int>()

        repository.addAll(List(3) { credential(siteName = "Site $it") }) { seen += it }

        assertEquals(listOf(1, 2, 3), seen)
    }

    @Test
    fun `delete removes the row`() = runTest {
        val id = repository.add(credential())

        repository.delete(id)

        assertEquals(0, repository.observeAll().first().size)
    }

    @Test
    fun `a password that will not open is reported and the others still open`() = runTest {
        repository.add(credential(siteName = "Altered"))
        repository.add(credential(siteName = "Never sealed"))
        repository.add(credential(siteName = "Fine"))
        dao.rows.value = dao.rows.value.map { row ->
            when (row.siteName) {
                // One character changed, as a failing flash block or an edited file would.
                "Altered" -> row.copy(encryptedPassword = row.encryptedPassword.flipLastByte())
                "Never sealed" -> row.copy(encryptedPassword = "not base64 at all!")
                else -> row
            }
        }

        val opened = repository.getAll().associateBy {
            when (it) {
                is StoredCredential.Readable -> it.credential.siteName
                is StoredCredential.Damaged -> it.summary.siteName
            }
        }

        assertTrue(opened["Altered"] is StoredCredential.Damaged)
        assertTrue(opened["Never sealed"] is StoredCredential.Damaged)
        assertEquals(PLAINTEXT, readable(opened["Fine"])?.password)
        // Everything but the password survives, which is what lets the entry be repaired.
        val damaged = repository.getById(1) as StoredCredential.Damaged
        assertEquals("vinay@example.com", damaged.summary.username)
        assertEquals("https://altered.example.com", damaged.summary.siteUrl)
    }

    private fun readable(stored: StoredCredential?) =
        (stored as? StoredCredential.Readable)?.credential

    private fun String.flipLastByte(): String {
        val payload = EncryptedPayload.fromBase64String(this)
        val altered = payload.ciphertext.copyOf().also { it[it.lastIndex] = (it.last() + 1).toByte() }
        return EncryptedPayload(payload.iv, altered).toBase64String()
    }

    @Test
    fun `listing, searching and matching never decrypt a password`() = runTest {
        repeat(50) { repository.add(credential(siteName = "Site $it")) }
        keyProvider.threads.clear()

        assertEquals(50, repository.observeAll().first().size)
        assertEquals(50, repository.search("site").first().size)
        assertEquals(50, repository.getSummaries().size)
        assertEquals(50, repository.findByUsername("vinay@example.com").size)
        assertEquals("Site 0", repository.observeById(1).first()?.siteName)

        // This was 50 on opening the list and 50 more per keystroke: 6.3 seconds of frozen screen
        // for 40 entries on a phone whose Keystore takes 150 ms per password.
        assertEquals(0, keyProvider.threads.size)
    }

    @Test
    fun `opening one credential decrypts one password`() = runTest {
        repeat(3) { repository.add(credential(siteName = "Site $it")) }
        keyProvider.threads.clear()

        repository.getById(2)

        assertEquals(1, keyProvider.threads.size)
    }

    @Test
    fun `encryption and decryption never run on the calling thread`() = runTest {
        val executor = Executors.newSingleThreadExecutor { Thread(it, "keystore") }
        try {
            val repository = repository(executor.asCoroutineDispatcher())

            val id = repository.add(credential())
            repository.addAll(listOf(credential()))
            repository.update(credential(id = id))
            repository.getById(id)
            repository.getAll()
            repository.getPassword(id)

            assertEquals(7, keyProvider.threads.size)
            assertTrue(keyProvider.threads.all { it.startsWith("keystore") })
        } finally {
            executor.shutdown()
        }
    }

    private companion object {
        const val PLAINTEXT = "correct-horse-battery-staple"
        val TOTP = TotpKey("JBSWY3DPEHPK3PXP", digits = 8)
    }
}
