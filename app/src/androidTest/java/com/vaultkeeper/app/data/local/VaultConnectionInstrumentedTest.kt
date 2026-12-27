package com.vaultkeeper.app.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultkeeper.app.security.VaultSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Locks and unlocks a real SQLCipher database underneath live queries.
 *
 * VaultConnectionTest covers when the database is opened and closed. What it cannot cover is how
 * Room and SQLCipher react: whether a file closed with a query running reopens cleanly, and whether
 * the key survives long enough for every connection the pool opens. Both are only true or false on
 * a device.
 */
@RunWith(AndroidJUnit4::class)
class VaultConnectionInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = VaultSession()

    private val vault = VaultConnection(
        session = session,
        open = { passphrase ->
            val database = Room.databaseBuilder(context, VaultDatabase::class.java, TEST_DB)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .build()
            OpenVault(database, database::close)
        },
        scope = scope,
    )

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun tearDown() {
        session.lock()
        scope.cancel()
        context.deleteDatabase(TEST_DB)
    }

    private fun credential(name: String, groupId: Long? = null) = CredentialEntity(
        siteName = name,
        siteUrl = null,
        username = "someone",
        encryptedPassword = "payload-$name",
        groupId = groupId,
        createdAt = 100,
        updatedAt = 200,
    )

    @Test
    fun rowsWrittenBeforeALockAreReadAfterTheNextUnlock() = runBlocking {
        repeat(20) { round ->
            session.unlock(PASSPHRASE)
            vault.use { it.credentialDao().insert(credential("Round $round")) }
            session.lock()
        }

        session.unlock(PASSPHRASE)
        assertEquals(20, vault.use { it.credentialDao().getSummaries() }.size)
    }

    @Test
    fun aLiveQueryRidesThroughLockAndUnlock() = runBlocking {
        val sizes = Channel<Int>(Channel.UNLIMITED)
        val collector = scope.launch {
            vault.observe { it.credentialDao().observeAll() }.collect { sizes.send(it.size) }
        }
        assertNull("nothing may be read while locked", withTimeoutOrNull(300) { sizes.receive() })

        session.unlock(PASSPHRASE)
        assertEquals(0, withTimeout(5_000) { sizes.receive() })

        session.lock()
        assertNull("a lock is not an empty vault", withTimeoutOrNull(300) { sizes.receive() })

        session.unlock(PASSPHRASE)
        vault.use { it.credentialDao().insert(credential("GitHub")) }
        withTimeout(5_000) { sizes.consumeAsFlow().first { it == 1 } }

        // The collector is still the one started before the first unlock.
        assertEquals(true, collector.isActive)
    }

    @Test
    fun summariesAreFoundThroughTheirGroupAndCarryIt() = runBlocking {
        session.unlock(PASSPHRASE)
        val groupId = vault.use { it.groupDao().insert(GroupEntity(name = "Work", createdAt = 1)) }
        vault.use {
            it.credentialDao().insert(credential("Jira", groupId))
            it.credentialDao().insert(credential("Netflix"))
        }

        // The search joins credential_groups, which has columns of the same names, so this is where
        // an unqualified column in the shortened SELECT would fail.
        val hit = vault.observe { it.credentialDao().search("wor") }.first().single()
        assertEquals("Jira", hit.credential.siteName)
        assertEquals("Work", hit.group?.name)
        assertEquals(200L, hit.credential.updatedAt)

        val ungrouped = vault.observe { it.credentialDao().search("netf") }.first().single()
        assertNull(ungrouped.group)
    }

    private companion object {
        const val TEST_DB = "connection-test.db"
        val PASSPHRASE = ByteArray(32) { (it + 1).toByte() }
    }
}
