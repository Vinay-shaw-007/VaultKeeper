package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

// LEARN: A storage-shaped twin of the domain Credential, kept separate so Room's annotations and
// column names never become the app's public vocabulary. The duplication buys freedom: renaming a
// column or splitting a table is a migration plus a mapper edit, invisible to domain and UI.
//
// The field is named `encryptedPassword`, not `password`, so the type system carries the invariant:
// there is no way to hand this class a plaintext password without the name at the call site
// reading as a lie. SQLCipher already encrypts the whole file, so this second per-field layer buys
// something specific -- the password stays sealed even while the vault is open and the rest of the
// row is readable, which is what limits the blast radius of a query log, a memory dump, or a future
// export feature that forgets to redact.
@Entity(tableName = CredentialEntity.TABLE_NAME)
data class CredentialEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "site_name")
    val siteName: String,
    @ColumnInfo(name = "site_url")
    val siteUrl: String?,
    val username: String,
    @ColumnInfo(name = "encrypted_password")
    val encryptedPassword: String,
    // `group` is a reserved word in SQL, so the column cannot share the field's name without
    // quoting it at every use site -- including inside the migration's raw SQL, where a missed
    // backtick is a syntax error found at runtime on a user's device. `group_name` sidesteps it.
    @ColumnInfo(name = "group_name")
    val group: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    companion object {
        const val TABLE_NAME: String = "credentials"
    }
}
