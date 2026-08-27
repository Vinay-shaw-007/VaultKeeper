package com.vaultkeeper.app.security

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM unit test. [RootDetectionManager] takes its inputs as constructor parameters precisely so
 * the compromised-device path can be proven without rooting anything or editing production code --
 * which is the acceptance criterion for forcing the dialog.
 */
class RootDetectionManagerTest {

    private val noSuPaths = emptyList<String>()

    @Test
    fun `clean device is SAFE`() {
        val detector = RootDetectionManager(
            suPaths = noSuPaths,
            buildTags = "release-keys",
            isEmulator = false,
        )

        assertEquals(RootStatus.SAFE, detector.check())
    }

    @Test
    fun `su binary present is ROOTED`() {
        // A path that exists on every machine running this test stands in for a real su binary,
        // so the check is exercised without depending on the host filesystem layout.
        val detector = RootDetectionManager(
            suPaths = listOf(System.getProperty("java.home")!!),
            buildTags = "release-keys",
            isEmulator = false,
        )

        assertEquals(RootStatus.ROOTED, detector.check())
    }

    @Test
    fun `test-keys on a physical device is ROOTED`() {
        val detector = RootDetectionManager(
            suPaths = noSuPaths,
            buildTags = "test-keys",
            isEmulator = false,
        )

        assertEquals(RootStatus.ROOTED, detector.check())
    }

    @Test
    fun `test-keys on an emulator is SAFE`() {
        val detector = RootDetectionManager(
            suPaths = noSuPaths,
            buildTags = "test-keys",
            isEmulator = true,
        )

        // Stock emulator images are AOSP builds signed with test keys. Without this exemption the
        // app would declare every developer emulator compromised and close on launch.
        assertEquals(RootStatus.SAFE, detector.check())
    }

    @Test
    fun `su binary on an emulator is still ROOTED`() {
        val detector = RootDetectionManager(
            suPaths = listOf(System.getProperty("java.home")!!),
            buildTags = "test-keys",
            isEmulator = true,
        )

        // The emulator exemption applies only to the test-keys signal. An actual su binary is
        // evidence of rooting wherever it is found.
        assertEquals(RootStatus.ROOTED, detector.check())
    }

    @Test
    fun `missing build tags does not crash`() {
        val detector = RootDetectionManager(
            suPaths = listOf("/definitely/not/a/real/path/su"),
            buildTags = null,
            isEmulator = false,
        )

        assertEquals(RootStatus.SAFE, detector.check())
    }
}
