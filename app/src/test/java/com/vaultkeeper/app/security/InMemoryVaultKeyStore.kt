package com.vaultkeeper.app.security

/**
 * [VaultKeyStore] in a few fields, standing in for SharedPreferences.
 *
 * Shared by every suite that needs a real PinManager without a device -- see [FakeKeyProvider] for
 * the same seam drawn around the Keystore. It is a top-level class rather than a private one
 * because two suites now build a PinManager, and two copies of this would drift.
 */
class InMemoryVaultKeyStore : VaultKeyStore {

    private var pinWrapped: String? = null
    private var salt: String? = null
    private var biometricWrapped: String? = null
    private var attempts = 0
    private var lockedUntil = 0L

    /** Set to make the next writes fail, as they do on a phone with no space left. */
    var full = false

    override fun readPinWrappedPassphrase(): String? = pinWrapped

    override fun readPinSalt(): String? = salt

    override fun writePinWrapping(record: String, salt: String): Boolean {
        if (full) return false
        pinWrapped = record
        this.salt = salt
        return true
    }

    override fun readBiometricWrappedPassphrase(): String? = biometricWrapped

    override fun writeBiometricWrappedPassphrase(record: String) {
        biometricWrapped = record
    }

    override fun clearBiometricWrappedPassphrase() {
        biometricWrapped = null
    }

    override fun readFailedAttempts(): Int = attempts

    override fun readLockedUntil(): Long = lockedUntil

    override fun writeFailures(attempts: Int, lockedUntil: Long) {
        this.attempts = attempts
        this.lockedUntil = lockedUntil
    }

    override fun clear() {
        pinWrapped = null
        salt = null
        biometricWrapped = null
        attempts = 0
        lockedUntil = 0L
    }
}
