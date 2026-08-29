package com.vaultkeeper.app.di

import android.content.Context
import androidx.room.Room
import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.VaultDatabase
import com.vaultkeeper.app.security.VaultPassphraseProvider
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
        passphraseProvider: VaultPassphraseProvider,
    ): VaultDatabase {
        // The factory retains this array in a private final field and re-reads it on every
        // reopen, so it must not be zeroed afterwards -- doing so breaks the next connection.
        val factory = SupportOpenHelperFactory(passphraseProvider.getOrCreatePassphrase())

        return Room.databaseBuilder(context, VaultDatabase::class.java, VaultDatabase.FILE_NAME)
            .openHelperFactory(factory)
            // Pre-release only. There has never been a shipped version 1 database holding real
            // data, so dropping and recreating on a schema change is cheaper than writing a
            // Migration nobody will ever run. This must become a real Migration before any
            // release build -- at that point a destructive fallback silently deletes user vaults.
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideCredentialDao(database: VaultDatabase): CredentialDao = database.credentialDao()
}
