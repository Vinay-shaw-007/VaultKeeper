package com.vaultkeeper.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

// LEARN: The certificate is not in the lookup, only in what comes back. An app whose developer has
// moved to a new signing key answers with several certificates, and any one of them will do, so that
// comparison belongs in AutofillLink where it can be tested without a database.
@Dao
interface AutofillLinkDao {

    @Query("SELECT * FROM autofill_links WHERE credential_id = :credentialId ORDER BY label COLLATE NOCASE ASC")
    fun observe(credentialId: Long): Flow<List<AutofillLinkEntity>>

    @Query("SELECT * FROM autofill_links WHERE package_name = :packageName AND web_host = :webHost")
    suspend fun find(packageName: String, webHost: String): List<AutofillLinkEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(link: AutofillLinkEntity)

    @Transaction
    suspend fun recognise(link: AutofillLinkEntity) {
        identify(link.credentialId, link.packageName, link.certificate, link.webHost, link.label)
        nameAfterApp(link.credentialId, link.packageName, link.label)
    }

    // OR REPLACE, for when the same app is there twice, once with its certificate and once without.
    @Query(
        "UPDATE OR REPLACE autofill_links SET certificate = :certificate, label = :label " +
            "WHERE credential_id = :credentialId AND package_name = :packageName AND " +
            "web_host = :webHost AND certificate IN ('', :certificate)"
    )
    suspend fun identify(
        credentialId: Long,
        packageName: String,
        certificate: String,
        webHost: String,
        label: String,
    )

    /** Only a login still called by the package name, which is nobody's choice of name. */
    @Query("UPDATE credentials SET site_name = :label WHERE id = :credentialId AND site_name = :packageName")
    suspend fun nameAfterApp(credentialId: Long, packageName: String, label: String)

    @Query(
        "DELETE FROM autofill_links WHERE credential_id = :credentialId AND " +
            "package_name = :packageName AND certificate = :certificate AND web_host = :webHost"
    )
    suspend fun delete(credentialId: Long, packageName: String, certificate: String, webHost: String)
}
