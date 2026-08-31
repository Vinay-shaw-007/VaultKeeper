package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A group plus how many credentials are filed under it, for the manage screen. */
data class GroupWithCount(
    val id: Long,
    val name: String,
    @ColumnInfo(name = "credential_count")
    val credentialCount: Int,
)

// LEARN: Counting in SQL rather than in Kotlin. The manage screen needs "Banking - 4 credentials"
// for every group at once, and the alternative -- loading the credentials and grouping them -- would
// decrypt every row in the vault to render a screen that shows no credential at all. A LEFT JOIN
// with COUNT touches the index and returns integers.
//
// LEFT, not INNER: an empty group must still appear, with a count of zero. An inner join would make
// groups vanish from their own management screen the moment they were emptied, which is exactly the
// behaviour this whole redesign exists to remove.
@Dao
interface GroupDao {

    @Query(
        """
        SELECT g.id AS id, g.name AS name, COUNT(c.id) AS credential_count
        FROM credential_groups g
        LEFT JOIN credentials c ON c.group_id = g.id
        GROUP BY g.id, g.name
        ORDER BY g.name COLLATE NOCASE ASC
        """
    )
    fun observeAllWithCounts(): Flow<List<GroupWithCount>>

    @Query("SELECT * FROM credential_groups ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<GroupEntity>

    /**
     * The case-insensitive lookup behind "does this group already exist".
     *
     * COLLATE NOCASE here and canonicalise in domain are two halves of one rule: this finds the
     * existing "Banking" when someone types "banking", and domain decides that they are the same
     * group rather than two. The unique index on the column cannot do it -- SQLite's default
     * collation is case-sensitive and Room's @Index cannot override that.
     */
    @Query("SELECT * FROM credential_groups WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): GroupEntity?

    @Query("SELECT * FROM credential_groups WHERE id = :id")
    suspend fun getById(id: Long): GroupEntity?

    @Insert
    suspend fun insert(entity: GroupEntity): Long

    @Query("UPDATE credential_groups SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    /**
     * Deletes the group only. Its credentials survive and become ungrouped, because the foreign key
     * on credentials.group_id is ON DELETE SET NULL -- see CredentialEntity.
     */
    @Query("DELETE FROM credential_groups WHERE id = :id")
    suspend fun deleteById(id: Long)
}
