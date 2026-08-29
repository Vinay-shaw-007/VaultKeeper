package com.vaultkeeper.app.security

// LEARN: This is what makes the lock screen mean something. Before, the SQLCipher passphrase could
// be recovered at any moment from a device-bound key that asked nothing of the user, so the app
// *could* have opened the vault whether or not anyone authenticated -- the lock was a UI gate, not
// a cryptographic one. Now the passphrase exists only here, in memory, and only after a PIN or a
// fingerprint actually unwrapped it. No unlock, no passphrase, no database.
//
// Deliberately not persisted anywhere: the whole point is that it lives for one process lifetime.
// Killing the app relocks the vault, which is why there is no "stay unlocked" state to leak.
//
// @Volatile because the unlock happens on a coroutine dispatcher and DatabaseModule reads it from
// whichever thread first injects the database; without it one thread could observe a stale null.
class VaultSession {

    @Volatile
    private var passphrase: ByteArray? = null

    val isUnlocked: Boolean
        get() = passphrase != null

    fun unlock(vaultPassphrase: ByteArray) {
        passphrase = vaultPassphrase
    }

    /**
     * The passphrase for the unlocked vault.
     *
     * @throws IllegalStateException if called before an unlock. That is a programming error -- a
     * screen reached the database without passing through the lock -- and failing loudly is the
     * point: silently returning null would let such a bug degrade into "the vault looks empty".
     */
    fun requirePassphrase(): ByteArray = checkNotNull(passphrase) {
        "The vault is locked. Something tried to open the database before authentication."
    }

    /**
     * Forgets the passphrase.
     *
     * The array is zeroed first. That is only a best effort -- SQLCipher's factory keeps its own
     * reference and the GC may have copied it -- but it costs nothing and shortens the window in
     * which a heap dump would contain the key.
     */
    fun lock() {
        passphrase?.fill(0)
        passphrase = null
    }
}
