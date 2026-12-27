package com.vaultkeeper.app.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory stand-in for Room. Keeps every row it is given so writes can be inspected.
 *
 * It stores entities and stitches the group on the way out, which is exactly what Room does for a
 * @Relation -- the fake holds the two tables separately, as the database does, rather than
 * pretending a credential carries its group.
 */
class FakeCredentialDao : CredentialDao {
    val rows = MutableStateFlow<List<CredentialEntity>>(emptyList())
    val groups = MutableStateFlow<List<GroupEntity>>(emptyList())
    val links = mutableListOf<AutofillLinkEntity>()
    private var nextId = 1L

    private fun CredentialEntity.group() = groups.value.find { it.id == groupId }

    private fun CredentialEntity.joined() = CredentialWithGroup(this, group(), links.filter { it.credentialId == id })

    private fun CredentialEntity.summary() = CredentialSummaryWithGroup(
        CredentialSummaryRow(
            id = id,
            siteName = siteName,
            siteUrl = siteUrl,
            username = username,
            groupId = groupId,
            createdAt = createdAt,
            updatedAt = updatedAt,
            hasNotes = encryptedNotes != null,
            hasTotp = encryptedTotp != null,
        ),
        group(),
    )

    override fun observeAll(): Flow<List<CredentialSummaryWithGroup>> =
        rows.map { list -> list.sortedBy { it.siteName.lowercase() }.map { it.summary() } }

    override fun search(query: String): Flow<List<CredentialSummaryWithGroup>> = rows.map { list ->
        list.filter {
            it.siteName.contains(query, ignoreCase = true) ||
                it.siteUrl.orEmpty().contains(query, ignoreCase = true) ||
                it.username.contains(query, ignoreCase = true) ||
                it.group()?.name.orEmpty().contains(query, ignoreCase = true)
        }.map { it.summary() }
    }

    override fun observeById(id: Long): Flow<CredentialSummaryWithGroup?> =
        rows.map { list -> list.find { it.id == id }?.summary() }

    override suspend fun getSummaries(): List<CredentialSummaryWithGroup> =
        rows.value.map { it.summary() }

    override suspend fun findByUsername(username: String): List<CredentialSummaryWithGroup> =
        rows.value.filter { it.username.equals(username, ignoreCase = true) }.map { it.summary() }

    override suspend fun getById(id: Long): CredentialWithGroup? =
        rows.value.find { it.id == id }?.joined()

    override suspend fun getEncryptedPassword(id: Long): String? =
        rows.value.find { it.id == id }?.encryptedPassword

    override suspend fun getAll(): List<CredentialWithGroup> =
        rows.value.sortedBy { it.siteName.lowercase() }.map { it.joined() }

    override suspend fun insertAll(entities: List<CredentialEntity>): List<Long> {
        val added = entities.map { it.copy(id = nextId++) }
        rows.value += added
        return added.map { it.id }
    }

    override suspend fun insertLinks(links: List<AutofillLinkEntity>) {
        this.links += links
    }

    override suspend fun update(entity: CredentialEntity) {
        rows.value = rows.value.map { if (it.id == entity.id) entity else it }
    }

    override suspend fun deleteById(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
    }
}

/** A vault whose only working table is [credentials]. */
class FakeVaultTables(private val credentials: CredentialDao = FakeCredentialDao()) : VaultTables {
    override fun credentialDao(): CredentialDao = credentials
    override fun groupDao(): GroupDao = error("This test has no groups table")
    override fun autofillLinkDao(): AutofillLinkDao = error("This test has no links table")
}
