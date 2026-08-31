package com.vaultkeeper.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

// LEARN: The Room entry point, held abstract so KSP can generate VaultDatabase_Impl at build time
// rather than reflecting at runtime. It is intentionally ignorant of SQLCipher: the encryption is
// injected as a SupportSQLiteOpenHelper.Factory when the builder runs in DataModule, which keeps
// this class buildable in tests against an unencrypted in-memory database.
// `exportSchema = true` writes schema JSON to app/schemas — the artifact that makes a future
// migration reviewable in a diff instead of guesswork.
@Database(
    entities = [CredentialEntity::class, GroupEntity::class],
    version = 4,
    exportSchema = true,
)
abstract class VaultDatabase : RoomDatabase() {

    abstract fun credentialDao(): CredentialDao

    abstract fun groupDao(): GroupDao

    companion object {
        const val FILE_NAME: String = "vaultkeeper.db"
    }
}
