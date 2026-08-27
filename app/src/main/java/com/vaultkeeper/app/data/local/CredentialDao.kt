package com.vaultkeeper.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// LEARN: The DAO is the only place raw SQL is allowed to exist. Reads return Flow, so Room emits a
// fresh list whenever the table changes and the UI never has to re-query by hand; writes are
// `suspend`, so Room refuses to run them on the main thread instead of silently blocking it.
// Filtering happens in SQL rather than in Kotlin because with SQLCipher every row read costs a
// page decryption — pushing the WHERE clause into the query keeps that cost proportional to hits.
@Dao
interface CredentialDao {

    @Query("SELECT * FROM credentials ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CredentialEntity>>

    @Query(
        """
        SELECT * FROM credentials
        WHERE title LIKE '%' || :query || '%'
           OR username LIKE '%' || :query || '%'
        ORDER BY title COLLATE NOCASE ASC
        """
    )
    fun search(query: String): Flow<List<CredentialEntity>>

    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun getById(id: Long): CredentialEntity?

    @Insert
    suspend fun insert(entity: CredentialEntity): Long

    @Update
    suspend fun update(entity: CredentialEntity)

    @Query("DELETE FROM credentials WHERE id = :id")
    suspend fun deleteById(id: Long)
}
