package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.CredentialEntity
import com.vaultkeeper.app.data.local.CredentialWithGroup
import com.vaultkeeper.app.data.local.GroupEntity
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.security.FakeKeyProvider
import com.vaultkeeper.app.security.KeystoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

/**
 * JVM unit test. The DAO is faked and the Keystore is substituted, but the encryption under test
 * is the real KeystoreManager doing real AES-256-GCM -- SunJCE and AndroidKeyStore implement the
 * same AES/GCM/NoPadding contract, so what is exercised here is the production mapping code.
 */
class CredentialRepositoryImplTest {

    /**
     * In-memory stand-in for Room. Keeps every row it is given so writes can be inspected.
     *
     * It stores entities and stitches the group on the way out, which is exactly what Room does for
     * a @Relation -- the fake holds the two tables separately, as the database does, rather than
     * pretending a credential carries its group.
     */
    private class FakeCredentialDao : CredentialDao {
        val rows = MutableStateFlow<List<CredentialEntity>>(emptyList())
        val groups = MutableStateFlow<List<GroupEntity>>(emptyList())
        private var nextId = 1L

        private fun CredentialEntity.joined() =
            CredentialWithGroup(this, groups.value.find { it.id == groupId })

        override fun observeAll(): Flow<List<CredentialWithGroup>> =
            rows.map { list -> list.sortedBy { it.siteName.lowercase() }.map { it.joined() } }

        override fun search(query: String): Flow<List<CredentialWithGroup>> = rows.map { list ->
            list.filter {
                it.siteName.contains(query, ignoreCase = true) ||
                    it.siteUrl.orEmpty().contains(query, ignoreCase = true) ||
                    it.username.contains(query, ignoreCase = true) ||
                    groups.value.find { g -> g.id == it.groupId }
                        ?.name.orEmpty().contains(query, ignoreCase = true)
            }.map { it.joined() }
        }

        override fun observeById(id: Long): Flow<CredentialWithGroup?> =
            rows.map { list -> list.find { it.id == id }?.joined() }

        override suspend fun getById(id: Long): CredentialWithGroup? =
            rows.value.find { it.id == id }?.joined()

        override suspend fun getAll(): List<CredentialWithGroup> =
            rows.value.sortedBy { it.siteName.lowercase() }.map { it.joined() }

        override suspend fun findByUsername(username: String): List<CredentialWithGroup> =
            rows.value.filter { it.username.equals(username, ignoreCase = true) }
                .map { it.joined() }

        override suspend fun insert(entity: CredentialEntity): Long {
            val id = nextId++
            rows.value += entity.copy(id = id)
            return id
        }

        override suspend fun insertAll(entities: List<CredentialEntity>): List<Long> =
            entities.map { insert(it) }

        override suspend fun update(entity: CredentialEntity) {
            rows.value = rows.value.map { if (it.id == entity.id) entity else it }
        }

        override suspend fun deleteById(id: Long) {
            rows.value = rows.value.filterNot { it.id == id }
        }
    }

    private val dao = FakeCredentialDao()
    private val keystore = KeystoreManager(FakeKeyProvider())
    private val repository = CredentialRepositoryImpl(dao, keystore)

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

        val loaded = repository.observeAll().first().single()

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
        assertEquals(listOf(PLAINTEXT, PLAINTEXT), repository.observeAll().first().map { it.password })
    }

    @Test
    fun `getById decrypts and a missing id returns null`() = runTest {
        val id = repository.add(credential())

        assertEquals(PLAINTEXT, repository.getById(id)?.password)
        assertNull(repository.getById(id + 999))
    }

    @Test
    fun `update replaces the stored row and re-encrypts the new password`() = runTest {
        val id = repository.add(credential())

        repository.update(credential(id = id, password = "rotated-password"))

        val stored = dao.rows.value.single()
        assertFalse(stored.encryptedPassword.contains("rotated-password"))
        assertEquals("rotated-password", repository.getById(id)?.password)
    }

    @Test
    fun `search matches site name, url and username, and decrypts the hits`() = runTest {
        repository.add(credential(siteName = "GitHub"))
        repository.add(credential(siteName = "Bank"))

        assertEquals(1, repository.search("github").first().size)
        assertEquals(PLAINTEXT, repository.search("github").first().single().password)
        // The username is shared by both rows and both urls end in example.com, so both match.
        assertEquals(2, repository.search("example.com").first().size)
        assertEquals(0, repository.search("nothing").first().size)
    }

    @Test
    fun `delete removes the row`() = runTest {
        val id = repository.add(credential())

        repository.delete(id)

        assertEquals(0, repository.observeAll().first().size)
    }

    private companion object {
        const val PLAINTEXT = "correct-horse-battery-staple"
    }
}
