package com.vaultkeeper.app.security

import android.os.Build
import java.io.File

/** Outcome of a tamper check. [SAFE] is never a guarantee, only an absence of evidence. */
enum class RootStatus { SAFE, ROOTED }

// LEARN: Root detection is evidence gathering, not a security boundary -- every signal here can be
// defeated by tools like Magisk that hide themselves from exactly these checks. It is worth doing
// because on a genuinely rooted device any other process can read this app's memory and pull the
// decrypted vault straight out of it, so the honest response is to refuse to run rather than to
// offer security the platform can no longer provide. Every input is injected rather than read from
// Build directly, so the logic is testable on a JVM with no device and no reflection.
class RootDetectionManager(
    private val suPaths: List<String> = DEFAULT_SU_PATHS,
    private val buildTags: String? = Build.TAGS,
    private val isEmulator: Boolean = detectEmulator(),
) {

    fun check(): RootStatus = when {
        hasSuBinary() -> RootStatus.ROOTED
        hasTestKeys() && !isEmulator -> RootStatus.ROOTED
        else -> RootStatus.SAFE
    }

    /**
     * Signal A: an `su` binary in a standard location.
     *
     * Detects: a rooting toolkit that installed a setuid helper so apps can request root.
     * False positive: developer or carrier ROMs occasionally ship an `su` that is inert without a
     * matching manager app, so presence proves availability, not that anything has used it.
     * False negative: Magisk installs outside these paths and hides them from unprivileged apps.
     */
    private fun hasSuBinary(): Boolean = suPaths.any { path ->
        // File.exists() throws SecurityException under some restrictive SELinux policies, and on
        // Android 11+ a denied path can surface as an unexpected error rather than false. A crash
        // in a security check would be worse than the check failing open, so it is swallowed and
        // treated as "no evidence found" per path.
        runCatching { File(path).exists() }.getOrDefault(false)
    }

    /**
     * Signal B: the build was signed with public AOSP test keys rather than a vendor release key.
     *
     * Detects: a custom or self-built ROM, which usually implies an unlocked bootloader.
     * False positive: **every stock Android emulator image reports test-keys**, which is why this
     * signal is ignored when [isEmulator] is true. Without that guard a clean emulator would be
     * declared compromised and the app would close on every developer machine.
     */
    private fun hasTestKeys(): Boolean = buildTags?.contains(TEST_KEYS) == true

    companion object {
        private const val TEST_KEYS = "test-keys"

        private val DEFAULT_SU_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
        )

        /**
         * Recognises the Android emulator from its build fingerprint. Emulator images are AOSP
         * builds signed with test keys, so they trip signal B without being compromised.
         */
        private fun detectEmulator(): Boolean =
            Build.FINGERPRINT.startsWith("generic") ||
                Build.FINGERPRINT.startsWith("unknown") ||
                Build.FINGERPRINT.contains("emulator") ||
                Build.MODEL.contains("Emulator") ||
                Build.MODEL.contains("Android SDK built for") ||
                Build.HARDWARE.contains("goldfish") ||
                Build.HARDWARE.contains("ranchu") ||
                Build.PRODUCT.contains("sdk_gphone") ||
                Build.PRODUCT == "google_sdk"
    }
}
