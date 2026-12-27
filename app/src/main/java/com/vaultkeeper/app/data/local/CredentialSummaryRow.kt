package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Relation

// LEARN: A credential row without its sealed columns, and the reason the list opens instantly.
//
// Every stored password is sealed by a Keystore key, and on a phone with a StrongBox chip one
// decryption takes about 150 ms, because the key never leaves a deliberately slow piece of
// hardware. The list used to read whole rows and decrypt all of them to draw ten bullet characters
// each: 40 entries froze a Galaxy S24 Ultra for 6.3 seconds after every unlock, and searching did
// it again on each keystroke.
//
// Leaving the column out of the query, rather than reading it and not decrypting, is what makes the
// rule impossible to break by accident. There is no field here to decrypt, so a screen that wants a
// password has to ask for one row by id.
data class CredentialSummaryRow(
    val id: Long,
    @ColumnInfo(name = "site_name")
    val siteName: String,
    @ColumnInfo(name = "site_url")
    val siteUrl: String?,
    val username: String,
    @ColumnInfo(name = "group_id")
    val groupId: Long?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "has_notes")
    val hasNotes: Boolean,
    @ColumnInfo(name = "has_totp")
    val hasTotp: Boolean,
) {
    companion object {
        /**
         * Everything but the sealed columns, qualified by table so it also works in a join. Of the
         * two that can be missing it says whether they are there, which needs no decryption.
         *
         * Listed rather than `SELECT *` because Room warns, rightly, about a query that fetches
         * columns its result type then ignores.
         */
        const val COLUMNS: String =
            "credentials.id, credentials.site_name, credentials.site_url, credentials.username, " +
                "credentials.group_id, credentials.created_at, credentials.updated_at, " +
                "credentials.encrypted_notes IS NOT NULL AS has_notes, " +
                "credentials.encrypted_totp IS NOT NULL AS has_totp"
    }
}

/** [CredentialWithGroup] without anything sealed; the same many-to-one relation, for the same reason. */
data class CredentialSummaryWithGroup(
    @Embedded val credential: CredentialSummaryRow,
    @Relation(parentColumn = "group_id", entityColumn = "id")
    val group: GroupEntity?,
)
