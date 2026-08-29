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
     * Case-insensitive substring match across the three readable columns.
     *
     * SQLite's LIKE is already case-insensitive for ASCII, but COLLATE NOCASE is stated explicitly
     * so the behaviour survives anyone later switching the operator or adding an index.
     */
    @Query(
        """
        SELECT * FROM credentials
        WHERE site_name LIKE '%' || :query || '%' COLLATE NOCASE
           OR site_url  LIKE '%' || :query || '%' COLLATE NOCASE
           OR username  LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY site_name COLLATE NOCASE ASC
        """
    )
    fun search(query: String): Flow<List<CredentialEntity>>

    @Query("SELECT * FROM credentials WHERE id = :id")
    fun observeById(id: Long): Flow<CredentialEntity?>

    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun getById(id: Long): CredentialEntity?

    /** One-shot snapshot of the whole table, for export. Not a Flow: see the repository. */
    @Query("SELECT * FROM credentials ORDER BY site_name COLLATE NOCASE ASC")
    suspend fun getAll(): List<CredentialEntity>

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
