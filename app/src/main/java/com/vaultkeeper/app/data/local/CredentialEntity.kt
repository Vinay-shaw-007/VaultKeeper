package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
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
//
// LEARN: `group_id` is a foreign key with ON DELETE SET NULL, and that clause is the whole delete
// policy for groups. Deleting a group has to leave its credentials alone -- managing folders must
// never destroy passwords -- and stating that in the schema means SQLite enforces it on every
// delete path, including one written years from now by someone who never read this file. The
// alternative, clearing the column in Kotlin first, is a rule that holds only while everybody
// remembers it. The index on the column is required by Room for a foreign key and is what keeps
// "every credential in this group" from scanning the table.
@Entity(
    tableName = CredentialEntity.TABLE_NAME,
    foreignKeys = [
        ForeignKey(
            entity = GroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["group_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["group_id"])],
)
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
    @ColumnInfo(name = "group_id")
    val groupId: Long?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    // Null, and not an encrypted empty string, for an entry that has none. So a query can say which
    // entries have them without opening anything, and most entries cost one decryption and not three.
    @ColumnInfo(name = "encrypted_notes")
    val encryptedNotes: String? = null,
    @ColumnInfo(name = "encrypted_totp")
    val encryptedTotp: String? = null,
) {
    companion object {
        const val TABLE_NAME: String = "credentials"
    }
}
