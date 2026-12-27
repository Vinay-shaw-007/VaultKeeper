package com.vaultkeeper.app.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// LEARN: This is what makes the lock screen mean something. Before, the SQLCipher passphrase could
// be recovered at any moment from a device-bound key that asked nothing of the user, so the app
// *could* have opened the vault whether or not anyone authenticated -- the lock was a UI gate, not
// a cryptographic one. Now the passphrase exists only here, in memory, and only after a PIN or a
// fingerprint actually unwrapped it. No unlock, no passphrase, no database.
//
// It is the single answer to "is the vault open", and it is observable because three things have to
// react when that answer changes: the UI swaps to the lock screen, VaultConnection closes the
// database, and every live query stops. They used to learn it by other means -- navigation for the
// UI, nothing at all for the database -- which is how lock() came to exist for months with no
// caller, and how a process restored by Android could land on the list with the vault shut.
//
// LEARN: Every array that crosses this class's boundary is copied, in both directions. lock() wipes
// the array it holds, and SQLCipher's open-helper factory keeps a reference to the one it is given
// and re-reads it when it reopens a connection. While those were the same array, locking would have
// silently replaced a live database's key with thirty-two zeroes.
class VaultSession {

    private var passphrase: ByteArray? = null

    private val _unlocked = MutableStateFlow(false)

    /** Whether the vault is open. What the UI follows. */
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private val _lockCount = MutableStateFlow(0)

    /**
     * How many times the vault has locked. What VaultConnection follows.
     *
     * A count, because a StateFlow only reports a value that differs from the last one its
     * collector saw. If the vault locks and reopens before a collector gets to run, [unlocked]
     * reads true both times and the lock in between never happened as far as it knows, which would
     * leave a query attached to a database that has been closed. A count cannot return to a value
     * it has already had.
     */
    val lockCount: StateFlow<Int> = _lockCount.asStateFlow()

    val isUnlocked: Boolean
        get() = _unlocked.value

    /** Opens the session with a copy of [vaultPassphrase]; wiping the original is the caller's. */
    @Synchronized
    fun unlock(vaultPassphrase: ByteArray) {
        passphrase?.fill(0)
        passphrase = vaultPassphrase.copyOf()
        _unlocked.value = true
    }

    /**
     * A copy of the passphrase, or null if the vault is locked.
     *
     * One call that answers both questions, rather than a check followed by a read, because the
     * vault can lock between the two.
     */
    @Synchronized
    fun copyPassphrase(): ByteArray? = passphrase?.copyOf()

    /**
     * Forgets the passphrase and tells everyone watching. Locking a locked vault does nothing.
     *
     * The array is zeroed first. That is only a best effort -- the GC may have copied it -- but it
     * costs nothing and shortens the window in which a heap dump would contain the key.
     */
    @Synchronized
    fun lock() {
        val current = passphrase ?: return
        current.fill(0)
        passphrase = null
        _unlocked.value = false
        _lockCount.value++
    }
}
