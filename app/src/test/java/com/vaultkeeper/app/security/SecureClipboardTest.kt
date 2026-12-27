package com.vaultkeeper.app.security

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit test of when a copied password is wiped, and when it is left alone. */
@OptIn(ExperimentalCoroutinesApi::class)
class SecureClipboardTest {

    /** A clipboard with Android's rule: anyone may write, only the focused app may look. */
    private class FakeClipboard : ClipboardAccess {
        var focused = true
        var label: String? = null
        var text: String? = null
        var sensitive = false

        override fun write(label: String, text: String, sensitive: Boolean) {
            this.label = label
            this.text = text
            this.sensitive = sensitive
        }

        override fun currentLabel(): String? = label.takeIf { focused }

        override fun clear() {
            label = null
            text = null
        }
    }

    private class FakeBackstop : ClipboardWipeBackstop {
        var scheduledFor: Long? = null
        override fun schedule(delayMillis: Long) { scheduledFor = delayMillis }
        override fun cancel() { scheduledFor = null }
    }

    private val clipboard = FakeClipboard()
    private val backstop = FakeBackstop()

    private fun TestScope.secureClipboard() = SecureClipboard(clipboard, backstop, backgroundScope)

    private fun TestScope.passThirtySeconds() {
        advanceTimeBy(SecureClipboard.WIPE_DELAY_MILLIS)
        runCurrent()
    }

    @Test
    fun `a password is wiped after thirty seconds in another app`() = runTest {
        secureClipboard().copySecret("hunter2")
        assertTrue(clipboard.sensitive)

        // The ordinary case, and the one that never worked: copy, switch to a browser, paste.
        clipboard.focused = false
        passThirtySeconds()

        assertNull(clipboard.text)
        assertNull(backstop.scheduledFor)
    }

    @Test
    fun `it is still there one moment earlier`() = runTest {
        secureClipboard().copySecret("hunter2")

        advanceTimeBy(SecureClipboard.WIPE_DELAY_MILLIS - 1)
        runCurrent()

        assertEquals("hunter2", clipboard.text)
    }

    @Test
    fun `something copied since is left alone when it can be seen`() = runTest {
        secureClipboard().copySecret("hunter2")
        clipboard.write("browser", "a paragraph", sensitive = false)

        passThirtySeconds()

        assertEquals("a paragraph", clipboard.text)
    }

    @Test
    fun `copying a username calls off the wipe`() = runTest {
        val secure = secureClipboard()
        secure.copySecret("hunter2")
        secure.copyOrdinary("alice")
        assertFalse(clipboard.sensitive)
        assertNull(backstop.scheduledFor)

        // Unable to look, the timer would clear whatever it found, which is now the username.
        clipboard.focused = false
        passThirtySeconds()

        assertEquals("alice", clipboard.text)
    }

    @Test
    fun `a second password gets its own thirty seconds`() = runTest {
        val secure = secureClipboard()
        secure.copySecret("first")
        advanceTimeBy(20_000)
        secure.copySecret("second")

        advanceTimeBy(20_000)
        runCurrent()
        assertEquals("second", clipboard.text)

        advanceTimeBy(10_000)
        runCurrent()
        assertNull(clipboard.text)
    }

    @Test
    fun `the system is asked to finish the job if this process cannot`() = runTest {
        secureClipboard().copySecret("hunter2")

        assertEquals(SecureClipboard.WIPE_DELAY_MILLIS, backstop.scheduledFor)
    }
}
