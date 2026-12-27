package com.vaultkeeper.app.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

// LEARN: The Room entry point, held abstract so KSP can generate VaultDatabase_Impl at build time
// rather than reflecting at runtime. It is intentionally ignorant of SQLCipher: the encryption is
// injected as a SupportSQLiteOpenHelper.Factory when the builder runs in DataModule, which keeps
// this class buildable in tests against an unencrypted in-memory database.
// `exportSchema = true` writes schema JSON to app/schemas — the artifact that makes a future
// migration reviewable in a diff instead of guesswork.
//
// LEARN: Version 1 is what the first release created on people's phones, so 1.json can never change
// again and the number only goes up. (It is not the first schema there ever was. Four existed during
// development and were folded into one before the release, which is possible exactly once.)
//
// Version 2 adds autofill_links, and version 3 the columns for notes and one-time codes. Each step
// is an AutoMigration: Room compares one schema file with the next while compiling and writes the
// SQL itself, so it cannot disagree with either. A step that has to
// *move* data, such as splitting a column, still needs a Migration written by hand. Either way
// VaultMigrationTest builds the old database from that file's own statements and opens it for real.
//
// There is no fallbackToDestructiveMigration, here or in DatabaseModule. A step that is missing
// makes the vault fail to open, which can be fixed in the next release. The fallback would empty it.
@Database(
    entities = [CredentialEntity::class, GroupEntity::class, AutofillLinkEntity::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class VaultDatabase : RoomDatabase(), VaultTables {

    abstract override fun credentialDao(): CredentialDao

    abstract override fun groupDao(): GroupDao

    abstract override fun autofillLinkDao(): AutofillLinkDao

    companion object {
        const val FILE_NAME: String = "vaultkeeper.db"
    }
}
