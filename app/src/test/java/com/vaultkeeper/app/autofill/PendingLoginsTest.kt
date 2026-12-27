package com.vaultkeeper.app.autofill

import com.vaultkeeper.app.domain.autofill.FilledLogin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: a readable password that is on its way to the screen that shows it. */
@OptIn(ExperimentalCoroutinesApi::class)
class PendingLoginsTest {

    private fun form(username: String) = FilledForm("com.app", FilledLogin(username, "hunter2", null))

    @Test
    fun `it is given up once`() = runTest {
        val pending = PendingLogins(backgroundScope)
        val token = pending.hold(form("alice"))

        assertTrue(pending.isHeld(token))
        assertEquals("alice", pending.take(token)?.login?.username)
        assertFalse(pending.isHeld(token))
        assertNull(pending.take(token))
    }

    @Test
    fun `it is given up only for the right token`() = runTest {
        val pending = PendingLogins(backgroundScope)
        val first = pending.hold(form("alice"))
        val second = pending.hold(form("bob"))

        assertNull(pending.take("guess"))
        assertNull(pending.take(first))
        assertEquals("bob", pending.take(second)?.login?.username)
    }

    @Test
    fun `it is dropped if nobody comes for it`() = runTest {
        val pending = PendingLogins(backgroundScope)
        val token = pending.hold(form("alice"))

        advanceTimeBy(60_000)
        runCurrent()

        assertNull(pending.take(token))
    }

    @Test
    fun `an older one running out does not take the newer one with it`() = runTest {
        val pending = PendingLogins(backgroundScope)
        pending.hold(form("alice"))
        advanceTimeBy(40_000)
        val token = pending.hold(form("bob"))
        advanceTimeBy(40_000)
        runCurrent()

        assertEquals("bob", pending.take(token)?.login?.username)
    }
}
