package com.vaultkeeper.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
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
// Note what is deliberately *not* searchable: the password, the notes and the one-time code key.
// Their stored form is ciphertext that changes on every write (fresh IV), so LIKE against it could
// never match anything, and making them searchable would defeat the point of encrypting them.
//
// LEARN: Two read shapes, split by whether the caller needs a password. Anything that returns more
// than one row for display or comparison returns CredentialSummaryWithGroup, which has no password
// column to decrypt; CredentialWithGroup carries it, and is returned only for one row by id, or for
// the whole vault by the export that exists to read it. See CredentialSummaryRow for what the old
// single shape cost.
//
// LEARN: Every read joins the group on, and every one of those is @Transaction. Room satisfies the
// @Relation with a second query, so without the annotation the credential rows and the group rows
// could be read either side of a write -- a credential could come back pointing at a group that the
// second query no longer finds. @Transaction makes the pair atomic.
@Dao
interface CredentialDao {

    @Transaction
    @Query(
        "SELECT ${CredentialSummaryRow.COLUMNS} FROM credentials " +
            "ORDER BY site_name COLLATE NOCASE ASC"
    )
    fun observeAll(): Flow<List<CredentialSummaryWithGroup>>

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
        SELECT ${CredentialSummaryRow.COLUMNS} FROM credentials
        LEFT JOIN credential_groups ON credential_groups.id = credentials.group_id
        WHERE credentials.site_name  LIKE '%' || :query || '%' COLLATE NOCASE
           OR credentials.site_url   LIKE '%' || :query || '%' COLLATE NOCASE
           OR credentials.username   LIKE '%' || :query || '%' COLLATE NOCASE
           OR credential_groups.name LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY credentials.site_name COLLATE NOCASE ASC
        """
    )
    fun search(query: String): Flow<List<CredentialSummaryWithGroup>>

    @Transaction
    @Query("SELECT ${CredentialSummaryRow.COLUMNS} FROM credentials WHERE id = :id")
    fun observeById(id: Long): Flow<CredentialSummaryWithGroup?>

    /** One-shot snapshot of every row, for matching. Not a Flow: autofill answers once. */
    @Transaction
    @Query("SELECT ${CredentialSummaryRow.COLUMNS} FROM credentials")
    suspend fun getSummaries(): List<CredentialSummaryWithGroup>

    /**
     * Candidates for duplicate detection.
     *
     * COLLATE NOCASE folds ASCII only, exactly as the search query above does -- enough for the
     * email addresses and handles usernames actually are, and the Kotlin side compares
     * case-insensitively again anyway, so this is a filter rather than the decision.
     */
    @Transaction
    @Query(
        "SELECT ${CredentialSummaryRow.COLUMNS} FROM credentials " +
            "WHERE username = :username COLLATE NOCASE"
    )
    suspend fun findByUsername(username: String): List<CredentialSummaryWithGroup>

    /** One row with its sealed password. */
    @Transaction
    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun getById(id: Long): CredentialWithGroup?

    /** The sealed password of one row and nothing else, because that is what most callers want. */
    @Query("SELECT encrypted_password FROM credentials WHERE id = :id")
    suspend fun getEncryptedPassword(id: Long): String?

    /** The whole table with its sealed passwords, for export. Not a Flow: see the repository. */
    @Transaction
    @Query("SELECT * FROM credentials ORDER BY site_name COLLATE NOCASE ASC")
    suspend fun getAll(): List<CredentialWithGroup>

    @Insert
    suspend fun insertAll(entities: List<CredentialEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLinks(links: List<AutofillLinkEntity>)

    /**
     * Adds credentials and the places they are remembered for, all of them or none.
     *
     * One transaction, so an interrupted import leaves the vault untouched and not half-filled. The
     * credential_id on the links coming in is ignored: it is only known once the row exists.
     */
    @Transaction
    suspend fun insertWithLinks(rows: List<NewCredentialRow>): List<Long> {
        val ids = insertAll(rows.map { it.credential })
        insertLinks(rows.zip(ids).flatMap { (row, id) -> row.links.map { it.copy(credentialId = id) } })
        return ids
    }

    @Update
    suspend fun update(entity: CredentialEntity)

    @Query("DELETE FROM credentials WHERE id = :id")
    suspend fun deleteById(id: Long)
}

/** A credential on its way in, with the places it is already remembered for. */
class NewCredentialRow(val credential: CredentialEntity, val links: List<AutofillLinkEntity>)
