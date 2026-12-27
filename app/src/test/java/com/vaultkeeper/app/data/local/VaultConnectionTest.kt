package com.vaultkeeper.app.data.local

import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test of when the database is open. What is inside it does not matter here. */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultConnectionTest {

    private val session = VaultSession()

    /** Every key a database was opened with, in order. */
    private val keys = mutableListOf<ByteArray>()

    /** The state of the newest key at the moment its database was closed. */
    private var keyWhenClosed: ByteArray? = null
    private var closed = 0

    private fun TestScope.connection() = VaultConnection(
        session = session,
        open = { passphrase ->
            keys += passphrase
            OpenVault(FakeVaultTables()) {
                closed++
                keyWhenClosed = passphrase.copyOf()
            }
        },
        scope = backgroundScope,
    ).also { runCurrent() }

    @Test
    fun `creating a connection while locked opens nothing`() = runTest {
        // Hilt builds this inside the autofill service, which exists while the vault is locked.
        // Resolving the database there used to kill the process.
        connection()

        assertEquals(0, keys.size)
    }

    @Test
    fun `a call made while locked waits for the unlock instead of failing`() = runTest {
        val vault = connection()

        // What happens when Android kills the app and restores it: the credential screen is asked
        // for its rows before anyone has entered a PIN. This used to crash on every such launch.
        val result = async { vault.use { "rows" } }
        runCurrent()
        assertFalse(result.isCompleted)
        assertEquals(0, keys.size)

        session.unlock(PASSPHRASE)

        assertEquals("rows", result.await())
        assertArrayEquals(PASSPHRASE, keys.single())
    }

    @Test
    fun `one database serves every call until the lock`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)

        val first = vault.use { it }
        val second = vault.use { it }

        assertSame(first, second)
        assertEquals(1, keys.size)
        assertEquals(0, closed)
    }

    @Test
    fun `locking closes the database and only then wipes its key`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        vault.use { }

        session.lock()
        runCurrent()

        assertEquals(1, closed)
        // SQLCipher re-reads the array whenever it opens another connection, so wiping it before
        // the close would hand a live database a key of zeroes.
        assertArrayEquals(PASSPHRASE, keyWhenClosed)
        assertArrayEquals(ByteArray(PASSPHRASE.size), keys.single())
    }

    @Test
    fun `the next unlock opens a new database`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        vault.use { }
        session.lock()
        runCurrent()

        session.unlock(PASSPHRASE)
        vault.use { }

        assertEquals(2, keys.size)
        assertArrayEquals(PASSPHRASE, keys.last())
    }

    @Test
    fun `a lock during a write lets the write finish before closing`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        val finish = CompletableDeferred<Unit>()
        val write = launch { vault.use { finish.await() } }
        runCurrent()

        session.lock()
        runCurrent()
        assertEquals(0, closed)

        finish.complete(Unit)
        write.join()
        assertEquals(1, closed)
    }

    @Test
    fun `an unlock before that write finishes keeps the database open`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        val finish = CompletableDeferred<Unit>()
        val write = launch { vault.use { finish.await() } }
        runCurrent()

        session.lock()
        runCurrent()
        session.unlock(PASSPHRASE)
        finish.complete(Unit)
        write.join()

        assertEquals(0, closed)
    }

    @Test
    fun `a failed call still releases the database`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        runCatching { vault.use { error("constraint failed") } }

        session.lock()
        runCurrent()

        assertEquals(1, closed)
    }

    @Test
    fun `a live query stops at the lock and resumes after the unlock`() = runTest {
        val vault = connection()
        val rows = MutableStateFlow(1)
        val seen = mutableListOf<Int>()
        backgroundScope.launch { vault.observe { rows }.collect { seen += it } }
        runCurrent()
        assertTrue(seen.isEmpty())

        session.unlock(PASSPHRASE)
        runCurrent()
        assertEquals(listOf(1), seen)

        session.lock()
        runCurrent()
        rows.value = 2
        runCurrent()
        assertEquals(listOf(1), seen)

        session.unlock(PASSPHRASE)
        runCurrent()
        assertEquals(listOf(1, 2), seen)
    }

    @Test
    fun `a live query survives a lock and unlock it never got to see`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        val databases = mutableListOf<VaultTables>()
        val seen = mutableListOf<Int>()
        backgroundScope.launch {
            vault.observe { tables ->
                databases += tables
                MutableStateFlow(databases.size)
            }.collect { seen += it }
        }
        runCurrent()

        // No chance to run in between: to a StateFlow of "unlocked" nothing has changed.
        session.lock()
        session.unlock(PASSPHRASE)
        runCurrent()

        assertEquals(listOf(1, 2), seen)
    }

    @Test
    fun `a live query that dies because the vault locked does not take its screen down`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)
        val die = CompletableDeferred<Unit>()
        val seen = mutableListOf<Int>()
        val collector = launch {
            vault.observe {
                flow {
                    emit(1)
                    die.await()
                    error("connection is closed")
                }
            }.collect { seen += it }
        }
        runCurrent()

        session.lock()
        die.complete(Unit)
        runCurrent()

        assertTrue(collector.isActive)
        collector.cancel()
    }

    @Test
    fun `the same failure while unlocked is not swallowed`() = runTest {
        val vault = connection()
        session.unlock(PASSPHRASE)

        val failure = runCatching {
            vault.observe { flow<Int> { error("database disk image is malformed") } }.first()
        }.exceptionOrNull()

        assertEquals("database disk image is malformed", failure?.message)
    }

    private companion object {
        val PASSPHRASE = ByteArray(32) { (it + 1).toByte() }
    }
}
