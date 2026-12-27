package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey

// LEARN: One login remembered for one app or website. The first table added after the app was
// released, so it is also the first thing a real user's vault is migrated for. See VaultDatabase.
//
// A table and not a column on the credential, because the relation goes both ways: a Google login is
// used in a dozen apps, and an app can have a personal login and a work one.
//
// ON DELETE CASCADE, where groups have SET NULL. The two look alike and are opposites: a credential
// outlives its group, but a memory of where a credential was used means nothing without it.
//
// The primary key is the whole fact, so the same one cannot be stored twice. It starts with
// credential_id, which also gives the foreign key the index Room wants for it.
@Entity(
    tableName = AutofillLinkEntity.TABLE_NAME,
    primaryKeys = ["credential_id", "package_name", "certificate", "web_host"],
    foreignKeys = [
        ForeignKey(
            entity = CredentialEntity::class,
            parentColumns = ["id"],
            childColumns = ["credential_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AutofillLinkEntity(
    @ColumnInfo(name = "credential_id")
    val credentialId: Long,
    @ColumnInfo(name = "package_name")
    val packageName: String,
    val certificate: String,
    @ColumnInfo(name = "web_host")
    val webHost: String,
    val label: String,
) {
    companion object {
        const val TABLE_NAME: String = "autofill_links"
    }
}
