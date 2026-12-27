package com.vaultkeeper.app.data.local

import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/** The DAOs, named apart from the database so a test can supply them without SQLCipher. */
interface VaultTables {
    fun credentialDao(): CredentialDao
    fun groupDao(): GroupDao
    fun autofillLinkDao(): AutofillLinkDao
}

/** An open database, paired with the only thing besides its tables that anyone does to it. */
class OpenVault(val tables: VaultTables, val close: () -> Unit)

// LEARN: The only way to reach the database, and the reason locking can actually close it. Room
// databases are normally process-wide singletons, and this one was: Hilt opened it on first use and
// nothing could ever close it again, so "locked" could at best have meant "the screen changed"
// while the decrypted connection stayed open behind it. Holding the connection here lets it follow
// the session -- opened by the first query after an unlock, closed when the session locks.
//
// LEARN: A query made while the vault is locked waits for an unlock; it does not fail. That is a
// deliberate reversal. Failing loudly sounded like the safer choice, and what it did in practice
// was crash the app every time Android killed it in the background: Navigation restored the
// credential list, the list asked for its rows, and the vault was shut. Waiting keeps the guarantee
// that mattered -- no unlock, no data -- and gives the restored screen its rows once there is one.
// A screen that should never have been reachable while locked now shows nothing, forever, which is
// the right thing for it to show.
//
// Constructing this opens nothing, so unlike before it is safe to inject into a component that can
// exist while the vault is locked, such as the autofill service.
class VaultConnection(
    private val session: VaultSession,
    private val open: (passphrase: ByteArray) -> OpenVault,
    scope: CoroutineScope,
) {

    private var vault: OpenVault? = null

    /** The array SQLCipher was handed. It re-reads it on reconnect, so it outlives open(). */
    private var key: ByteArray? = null

    /** Calls to [use] still running. The database is never closed underneath one. */
    private var users = 0

    init {
        scope.launch { session.lockCount.collect { closeIfIdle() } }
    }

    /**
     * Runs [block] against the open vault, waiting for an unlock first if there has to be one.
     *
     * If the session locks while [block] is running, the database stays open until it returns. An
     * import interrupted by the auto-lock should land whole rather than fail halfway, and closing
     * the file under a running statement is an error rather than a cancellation.
     */
    suspend fun <R> use(block: suspend (VaultTables) -> R): R {
        val acquired = acquire()
        try {
            return block(acquired)
        } finally {
            release()
        }
    }

    /**
     * A live query that follows the lock: it stops when the vault locks and runs again, against the
     * reopened database, after the next unlock. Collectors never see the gap as an empty vault.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <R> observe(query: (VaultTables) -> Flow<R>): Flow<R> =
        session.lockCount.flatMapLatest { locksSoFar ->
            flow {
                session.unlocked.first { it }
                // Null only if the vault has locked again already, which restarts this block.
                val tables = openOrNull() ?: return@flow
                emitAll(query(tables))
            }.catch { failure ->
                // Locking closes the database without waiting for this collector to be cancelled,
                // so a query caught mid-flight fails with "connection is closed". That is the lock
                // working. The same failure without a lock is a real one and still propagates.
                if (session.lockCount.value == locksSoFar) throw failure
            }
        }

    private suspend fun acquire(): VaultTables {
        while (true) {
            session.unlocked.first { it }
            // Null only if the vault locked again between those two lines, so wait again.
            synchronized(this) { openOrNull()?.also { users++ } }?.let { return it }
        }
    }

    @Synchronized
    private fun openOrNull(): VaultTables? {
        if (!session.isUnlocked) return null
        vault?.let { return it.tables }

        val passphrase = session.copyPassphrase() ?: return null
        key = passphrase
        return open(passphrase).also { vault = it }.tables
    }

    @Synchronized
    private fun release() {
        users--
        closeIfIdle()
    }

    @Synchronized
    private fun closeIfIdle() {
        if (users > 0 || session.isUnlocked) return
        vault?.close?.invoke()
        vault = null
        key?.fill(0)
        key = null
    }
}
