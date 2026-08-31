package com.vaultkeeper.app.di

import android.content.Context
import androidx.room.Room
import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.GroupDao
import com.vaultkeeper.app.data.local.VaultDatabase
import com.vaultkeeper.app.security.VaultSession
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

// LEARN: What SQLCipher does that column-level encryption does not -- it replaces SQLite's storage
// engine, so every database page is encrypted on the way to disk and decrypted on the way back.
// That covers things column encryption cannot reach: table and column *names*, indexes, the
// write-ahead log, temp files, and freelist pages still holding deleted rows. Encrypting individual
// columns in Room would leave the schema, row counts, and index contents readable, and would make
// WHERE and ORDER BY on those columns impossible. The trade is that the whole file is one unit --
// once the passphrase is in memory the entire vault is queryable, so per-field encryption on top
// still has a role for the few values that should stay sealed even while the vault is open.
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideVaultDatabase(
        @ApplicationContext context: Context,
        session: VaultSession,
    ): VaultDatabase {
        // LEARN: The passphrase comes from the unlocked session, not from storage. That single
        // change is what makes the lock screen cryptographic rather than cosmetic: there is no
        // longer any way to obtain it without a PIN or a fingerprint having unwrapped it first.
        // requirePassphrase() throws if the vault is locked, which is safe here because Hilt builds
        // this lazily and nothing injects a repository before the list screen -- i.e. after unlock.
        //
        // The factory retains this array in a private final field and re-reads it on every
        // reopen, so it must not be zeroed afterwards -- doing so breaks the next connection.
        val factory = SupportOpenHelperFactory(session.requirePassphrase())

        return Room.databaseBuilder(context, VaultDatabase::class.java, VaultDatabase.FILE_NAME)
            .openHelperFactory(factory)
            // LEARN: No .addMigrations here, and no fallbackToDestructiveMigration either -- and
            // the second absence is the deliberate one.
            //
            // There is nothing to migrate *from*. The schema reached version 4 during development
            // and was collapsed back to a single version 1 before the first release, because a
            // migration carries a real user's data across a schema change and this app has never
            // had a released version, so no version 1, 2 or 3 database has ever existed outside
            // this repository's own devices. Keeping three migrations and their 300-line test to
            // serve nobody would have meant maintaining them through every future schema change.
            // The one thing worth rescuing from that suite -- the proof that ON DELETE SET NULL is
            // genuinely in force -- moved to VaultSchemaTest, which needs no migration to assert
            // it.
            //
            // That reasoning expires the moment this ships. From the first Play release onward
            // every schema change needs a Migration added here, because from then on there are
            // databases in the world that this build did not create. The missing destructive
            // fallback is what enforces that: a schema change without a migration fails loudly
            // when the database opens, rather than silently emptying a vault the user cannot
            // recover except from an export file.
            .build()
    }

    @Provides
    fun provideCredentialDao(database: VaultDatabase): CredentialDao = database.credentialDao()

    @Provides
    fun provideGroupDao(database: VaultDatabase): GroupDao = database.groupDao()
}
