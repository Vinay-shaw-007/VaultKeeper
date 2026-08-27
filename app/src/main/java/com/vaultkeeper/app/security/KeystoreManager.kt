package com.vaultkeeper.app.security

import javax.crypto.SecretKey

// LEARN: Owns the one key the vault's security actually rests on, held in the AndroidKeyStore so
// the raw bytes live in hardware (TEE/StrongBox) and are never readable by this process — code can
// ask the key to do work, but cannot exfiltrate it. That is why this is its own class rather than a
// helper inside VaultCrypto: key *lifecycle* (create, rotate, invalidate on new biometric
// enrolment, wipe on lock-out) is a different concern from encrypting a payload with it.
class KeystoreManager {

    /** Returns the vault's master key, creating it on first use. */
    fun getOrCreateVaultKey(): SecretKey =
        TODO("Phase 2: KeyGenParameterSpec with setUserAuthenticationRequired + StrongBox fallback")

    /** True once the master key exists, i.e. the vault has been initialised on this device. */
    fun hasVaultKey(): Boolean =
        TODO("Phase 2: KeyStore.getInstance for AndroidKeyStore, then containsAlias")

    /** Destroys the master key, which renders the encrypted database permanently unreadable. */
    fun deleteVaultKey(): Unit =
        TODO("Phase 2: used by panic-wipe and by failed-unlock lockout")
}
