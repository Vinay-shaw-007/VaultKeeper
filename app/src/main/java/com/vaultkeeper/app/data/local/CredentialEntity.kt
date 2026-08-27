package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

// LEARN: A storage-shaped twin of the domain Credential, kept separate so Room's annotations and
// column names never become the app's public vocabulary. The duplication buys freedom: renaming a
// column or splitting a table is a migration plus a mapper edit, invisible to domain and UI.
// `password` is stored as plain text *inside the database file* on purpose — SQLCipher encrypts
// the whole file at rest, so a second per-field layer is a Phase-3 decision, not a default.
@Entity(tableName = CredentialEntity.TABLE_NAME)
data class CredentialEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val username: String,
    val password: String,
    val url: String?,
    val notes: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    companion object {
        const val TABLE_NAME: String = "credentials"
    }
}
