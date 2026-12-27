package com.vaultkeeper.app.di

import android.content.Context
import androidx.room.Room
import com.vaultkeeper.app.data.local.OpenVault
import com.vaultkeeper.app.data.local.VaultConnection
import com.vaultkeeper.app.data.local.VaultDatabase
import com.vaultkeeper.app.security.VaultSession
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
//
// LEARN: What is provided is a VaultConnection, not a VaultDatabase or its DAOs. A singleton
// database can be opened once and never closed, so locking the vault could not reach it, and
// merely injecting it while locked threw. The connection opens the file after an unlock and closes
// it on a lock, and everything that wants a DAO asks it at the moment of use.
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideVaultConnection(
        @ApplicationContext context: Context,
        session: VaultSession,
    ): VaultConnection = VaultConnection(
        session = session,
        open = { passphrase ->
            val database = openVaultDatabase(context, passphrase)
            OpenVault(tables = database, close = database::close)
        },
        // Its own scope because it outlives every screen, and off the main thread because closing
        // checkpoints the write-ahead log.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    /**
     * The production database configuration.
     *
     * The passphrase comes from the unlocked session, not from storage, which is what makes the
     * lock screen cryptographic rather than cosmetic: there is no way to obtain it without a PIN
     * or a fingerprint having unwrapped it first.
     *
     * The factory retains [passphrase] in a private final field and re-reads it on every reopen,
     * so it must stay intact for as long as the database is open. VaultConnection owns the array
     * and wipes it after closing.
     */
    private fun openVaultDatabase(context: Context, passphrase: ByteArray): VaultDatabase =
        Room.databaseBuilder(context, VaultDatabase::class.java, VaultDatabase.FILE_NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            // LEARN: No fallbackToDestructiveMigration, and that absence is deliberate. The app has
            // shipped, so there are vaults in the world that this build did not create, and every
            // schema change needs a step from the old one: an AutoMigration in VaultDatabase, or a
            // Migration added here when data has to be moved. Without the fallback, forgetting one
            // makes the database refuse to open. With it, the same mistake would silently empty a
            // vault whose only other copy is an export file the user may never have made.
            .build()
}
