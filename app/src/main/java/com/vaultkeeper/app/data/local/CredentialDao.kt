package com.vaultkeeper.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// LEARN: The DAO is the only place raw SQL is allowed to exist. Reads return Flow, so Room emits a
// fresh list whenever the table changes and the UI never has to re-query by hand; writes are
// `suspend`, so Room refuses to run them on the main thread instead of silently blocking it.
//
// Search filters in SQL rather than in Kotlin because with SQLCipher every row read costs a page
// decryption -- pushing the WHERE clause into the query keeps that cost proportional to hits.
// Note what is deliberately *not* searchable: encrypted_password. Its stored form is ciphertext
// that changes on every write (fresh IV), so LIKE against it could never match anything, and
// making passwords searchable would defeat the point of encrypting the column.
//
// LEARN: Every read returns CredentialWithGroup, and every one of those is @Transaction. Room
// satisfies the @Relation with a second query, so without the annotation the credential rows and
// the group rows could be read either side of a write -- a credential could come back pointing at a
// group that the second query no longer finds. @Transaction makes the pair atomic.
@Dao
interface CredentialDao {

    @Transaction
    @Query("SELECT * FROM credentials ORDER BY site_name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CredentialWithGroup>>

    /**
     * Case-insensitive substring match across the readable columns, including the group's name.
     *
     * The group name lives in another table now, so matching it needs a join -- but only for the
     * WHERE clause. The SELECT still returns credential rows and Room attaches each group itself;
     * selecting the joined columns instead would duplicate what @Relation already does.
     *
     * LEFT JOIN, not INNER: an ungrouped credential has a null group_id and must still be findable
     * by its own name. An inner join would quietly make the whole Ungrouped bucket unsearchable.
     */
    @Transaction
    @Query(
        """
        SELECT c.* FROM credentials c
        LEFT JOIN credential_groups g ON g.id = c.group_id
        WHERE c.site_name LIKE '%' || :query || '%' COLLATE NOCASE
           OR c.site_url  LIKE '%' || :query || '%' COLLATE NOCASE
           OR c.username  LIKE '%' || :query || '%' COLLATE NOCASE
           OR g.name      LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY c.site_name COLLATE NOCASE ASC
        """
    )
    fun search(query: String): Flow<List<CredentialWithGroup>>

    @Transaction
    @Query("SELECT * FROM credentials WHERE id = :id")
    fun observeById(id: Long): Flow<CredentialWithGroup?>

    @Transaction
    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun getById(id: Long): CredentialWithGroup?

    /** One-shot snapshot of the whole table, for export. Not a Flow: see the repository. */
    @Transaction
    @Query("SELECT * FROM credentials ORDER BY site_name COLLATE NOCASE ASC")
    suspend fun getAll(): List<CredentialWithGroup>

    /**
     * Candidates for duplicate detection.
     *
     * COLLATE NOCASE folds ASCII only, exactly as the search query above does -- enough for the
     * email addresses and handles usernames actually are, and the Kotlin side compares
     * case-insensitively again anyway, so this is a filter rather than the decision.
     */
    @Transaction
    @Query("SELECT * FROM credentials WHERE username = :username COLLATE NOCASE")
    suspend fun findByUsername(username: String): List<CredentialWithGroup>

    @Insert
    suspend fun insert(entity: CredentialEntity): Long

    /**
     * Bulk insert for import.
     *
     * Room runs a single @Insert of a list inside one transaction, which is the property that
     * matters here: an interrupted import leaves the vault untouched rather than half-filled.
     */
    @Insert
    suspend fun insertAll(entities: List<CredentialEntity>): List<Long>

    @Update
    suspend fun update(entity: CredentialEntity)

    @Query("DELETE FROM credentials WHERE id = :id")
    suspend fun deleteById(id: Long)
}
