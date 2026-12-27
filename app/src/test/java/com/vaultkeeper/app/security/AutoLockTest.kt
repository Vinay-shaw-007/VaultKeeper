package com.vaultkeeper.app.security

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test: the minute is served in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoLockTest {

    private val session = VaultSession().apply { unlock(ByteArray(32)) }

    /** The phone's clock. Separate from the test scheduler so that a timer can be made to be late. */
    private var now = 1_000_000L

    private fun TestScope.autoLock() = AutoLock(
        session = session,
        scope = backgroundScope,
        elapsedMillis = { now },
        timeoutMillis = TIMEOUT,
    )

    private fun TestScope.pass(millis: Long) {
        now += millis
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun `the vault locks after a minute off screen`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped()

        pass(TIMEOUT - 1)
        assertTrue(session.isUnlocked)

        pass(1)
        assertFalse(session.isUnlocked)
    }

    @Test
    fun `it stays open for as long as the app is on screen`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()

        pass(TIMEOUT * 60)

        assertTrue(session.isUnlocked)
    }

    @Test
    fun `coming back in time starts the minute over`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped()
        pass(TIMEOUT - 1)

        autoLock.onActivityStarted()
        pass(TIMEOUT)
        assertTrue(session.isUnlocked)

        autoLock.onActivityStopped()
        pass(TIMEOUT - 1)
        assertTrue(session.isUnlocked)
    }

    @Test
    fun `one activity covering another is not leaving`() = runTest {
        val autoLock = autoLock()
        // The order Android uses: the new activity starts before the old one stops.
        autoLock.onActivityStarted()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped()

        pass(TIMEOUT * 2)

        assertTrue(session.isUnlocked)
    }

    @Test
    fun `a frozen process is locked before it shows anything`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped()

        // The clock moves and no timer runs, which is what being frozen looks like from inside.
        now += TIMEOUT
        assertTrue(session.isUnlocked)

        autoLock.onActivityStarted()

        assertFalse(session.isUnlocked)
    }

    @Test
    fun `a frozen process is locked before it answers autofill`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped()

        now += TIMEOUT - 1
        autoLock.lockIfExpired()
        assertTrue(session.isUnlocked)

        now += 1
        autoLock.lockIfExpired()
        assertFalse(session.isUnlocked)
    }

    private companion object {
        const val TIMEOUT = 60_000L
    }
}
