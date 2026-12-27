package com.vaultkeeper.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

// LEARN: The Room entry point, held abstract so KSP can generate VaultDatabase_Impl at build time
// rather than reflecting at runtime. It is intentionally ignorant of SQLCipher: the encryption is
// injected as a SupportSQLiteOpenHelper.Factory when the builder runs in DataModule, which keeps
// this class buildable in tests against an unencrypted in-memory database.
// `exportSchema = true` writes schema JSON to app/schemas — the artifact that makes a future
// migration reviewable in a diff instead of guesswork.
//
// LEARN: `version = 1` despite four schemas having existed. The schema went 1 → 4 during
// development and was collapsed back to a single baseline before the first release: a migration
// exists to carry a released user's data forward, and there are no released users, so the three
// migrations could only ever have run on this project's own devices. Once this ships that stops
// being true and the number only goes up, with a Migration in DatabaseModule for every step —
// see the note there.
@Database(
    entities = [CredentialEntity::class, GroupEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class VaultDatabase : RoomDatabase(), VaultTables {

    abstract override fun credentialDao(): CredentialDao

    abstract override fun groupDao(): GroupDao

    companion object {
        const val FILE_NAME: String = "vaultkeeper.db"
    }
}
