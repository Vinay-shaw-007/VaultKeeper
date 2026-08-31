package com.vaultkeeper.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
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
@Dao
interface CredentialDao {

    @Query("SELECT * FROM credentials ORDER BY site_name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CredentialEntity>>

    /**
     * Case-insensitive substring match across the four readable columns.
     *
     * SQLite's LIKE is already case-insensitive for ASCII, but COLLATE NOCASE is stated explicitly
     * so the behaviour survives anyone later switching the operator or adding an index.
     */
    @Query(
        """
        SELECT * FROM credentials
        WHERE site_name  LIKE '%' || :query || '%' COLLATE NOCASE
           OR site_url   LIKE '%' || :query || '%' COLLATE NOCASE
           OR username   LIKE '%' || :query || '%' COLLATE NOCASE
           OR group_name LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY site_name COLLATE NOCASE ASC
        """
    )
    fun search(query: String): Flow<List<CredentialEntity>>

    /**
     * Every group in use, as a DISTINCT over the column -- there is no groups table.
     *
     * The empty-string guard is belt and braces: CredentialGroups.normalise already turns blank
     * input into null on the way in, so a "" group should not exist. If one ever did it would
     * render as a nameless section indistinguishable from Ungrouped, which is worth one predicate
     * to make impossible rather than a bug report to diagnose later.
     */
    @Query(
        """
        SELECT DISTINCT group_name FROM credentials
        WHERE group_name IS NOT NULL AND group_name != ''
        ORDER BY group_name COLLATE NOCASE ASC
        """
    )
    fun observeGroups(): Flow<List<String>>

    @Query("SELECT * FROM credentials WHERE id = :id")
    fun observeById(id: Long): Flow<CredentialEntity?>

    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun getById(id: Long): CredentialEntity?

    /** One-shot snapshot of the whole table, for export. Not a Flow: see the repository. */
    @Query("SELECT * FROM credentials ORDER BY site_name COLLATE NOCASE ASC")
    suspend fun getAll(): List<CredentialEntity>

    /**
     * Candidates for duplicate detection.
     *
     * COLLATE NOCASE folds ASCII only, exactly as the search query above does -- enough for the
     * email addresses and handles usernames actually are, and the Kotlin side compares
     * case-insensitively again anyway, so this is a filter rather than the decision.
     */
    @Query("SELECT * FROM credentials WHERE username = :username COLLATE NOCASE")
    suspend fun findByUsername(username: String): List<CredentialEntity>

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
