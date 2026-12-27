package com.vaultkeeper.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: who owns which copy of the passphrase, and when it is gone. */
class VaultSessionTest {

    private val session = VaultSession()

    @Test
    fun `the vault is open between unlock and lock`() {
        assertFalse(session.unlocked.value)

        session.unlock(ByteArray(32) { 7 })
        assertTrue(session.unlocked.value)

        session.lock()
        assertFalse(session.unlocked.value)
        assertNull(session.copyPassphrase())
    }

    @Test
    fun `a lock is countable even if the vault reopens at once`() {
        session.unlock(ByteArray(32) { 7 })
        val before = session.lockCount.value

        session.lock()
        session.unlock(ByteArray(32) { 7 })
        assertEquals(before + 1, session.lockCount.value)

        // Entering the PIN again, as exporting requires, is not a lock.
        session.unlock(ByteArray(32) { 7 })
        assertEquals(before + 1, session.lockCount.value)
    }

    @Test
    fun `locking does not reach the key an open database is using`() {
        session.unlock(ByteArray(32) { 7 })
        val databaseKey = session.copyPassphrase()

        session.lock()

        assertArrayEquals(ByteArray(32) { 7 }, databaseKey)
    }

    @Test
    fun `wiping the caller's array does not reach the session`() {
        val unwrapped = ByteArray(32) { 7 }
        session.unlock(unwrapped)

        unwrapped.fill(0)

        assertArrayEquals(ByteArray(32) { 7 }, session.copyPassphrase())
    }
}
