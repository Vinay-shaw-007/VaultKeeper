package com.vaultkeeper.app.di

import android.content.Context
import androidx.room.Room
import com.vaultkeeper.app.data.local.CredentialDao
import com.vaultkeeper.app.data.local.CredentialsMigration1To2
import com.vaultkeeper.app.data.local.VaultDatabase
import com.vaultkeeper.app.security.KeystoreManager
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
        keystoreManager: KeystoreManager,
    ): VaultDatabase {
        // The factory retains this array in a private final field and re-reads it on every
        // reopen, so it must not be zeroed afterwards -- doing so breaks the next connection.
        val factory = SupportOpenHelperFactory(passphraseProvider.getOrCreatePassphrase())

        return Room.databaseBuilder(context, VaultDatabase::class.java, VaultDatabase.FILE_NAME)
            .openHelperFactory(factory)
            // No destructive fallback. Every schema change from here needs a Migration listed
            // here, and a missing one now fails loudly at open time instead of silently emptying
            // the vault. CredentialsMigration1To2 needs the Keystore because version 1 stored
            // passwords in plaintext and version 2 stores them encrypted.
            .addMigrations(CredentialsMigration1To2(keystoreManager))
            .build()
    }

    @Provides
    fun provideCredentialDao(database: VaultDatabase): CredentialDao = database.credentialDao()
}
