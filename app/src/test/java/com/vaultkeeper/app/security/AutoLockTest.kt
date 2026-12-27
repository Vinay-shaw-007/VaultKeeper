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
        timeoutMillis = { timeout },
    )

    /** What the user has chosen in Settings. */
    private var timeout = TIMEOUT

    private fun TestScope.pass(millis: Long) {
        now += millis
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun `the vault locks after a minute off screen`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped(restarting = false)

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
        autoLock.onActivityStopped(restarting = false)
        pass(TIMEOUT - 1)

        autoLock.onActivityStarted()
        pass(TIMEOUT)
        assertTrue(session.isUnlocked)

        autoLock.onActivityStopped(restarting = false)
        pass(TIMEOUT - 1)
        assertTrue(session.isUnlocked)
    }

    @Test
    fun `one activity covering another is not leaving`() = runTest {
        val autoLock = autoLock()
        // The order Android uses: the new activity starts before the old one stops.
        autoLock.onActivityStarted()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped(restarting = false)

        pass(TIMEOUT * 2)

        assertTrue(session.isUnlocked)
    }

    @Test
    fun `a frozen process is locked before it shows anything`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        autoLock.onActivityStopped(restarting = false)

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
        autoLock.onActivityStopped(restarting = false)

        now += TIMEOUT - 1
        autoLock.lockIfExpired()
        assertTrue(session.isUnlocked)

        now += 1
        autoLock.lockIfExpired()
        assertFalse(session.isUnlocked)
    }

    @Test
    fun `locking immediately means as soon as the app is out of sight`() = runTest {
        timeout = LockTimeout.IMMEDIATELY.millis
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        assertTrue(session.isUnlocked)

        autoLock.onActivityStopped(restarting = false)
        runCurrent()

        assertFalse(session.isUnlocked)
    }

    @Test
    fun `turning the phone is not leaving, even when locking immediately`() = runTest {
        timeout = LockTimeout.IMMEDIATELY.millis
        val autoLock = autoLock()
        autoLock.onActivityStarted()

        autoLock.onActivityStopped(restarting = true)
        pass(300)
        autoLock.onActivityStarted()
        pass(TIMEOUT)

        assertTrue(session.isUnlocked)
    }

    @Test
    fun `an activity that never comes back from a restart still locks`() = runTest {
        timeout = LockTimeout.IMMEDIATELY.millis
        val autoLock = autoLock()
        autoLock.onActivityStarted()

        autoLock.onActivityStopped(restarting = true)
        pass(TIMEOUT)

        assertFalse(session.isUnlocked)
    }

    @Test
    fun `a new choice applies the next time the app is left`() = runTest {
        val autoLock = autoLock()
        autoLock.onActivityStarted()
        timeout = LockTimeout.FIVE_MINUTES.millis
        autoLock.onActivityStopped(restarting = false)

        pass(TIMEOUT)
        assertTrue(session.isUnlocked)

        pass(LockTimeout.FIVE_MINUTES.millis - TIMEOUT)
        assertFalse(session.isUnlocked)
    }

    private companion object {
        const val TIMEOUT = 60_000L
    }
}
