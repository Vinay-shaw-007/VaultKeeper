package com.vaultkeeper.app.security

// LEARN: Turns the Keystore-held key into the SQLCipher passphrase and handles any per-field
// encryption. Split from KeystoreManager so the algorithm choices (AES-GCM, IV handling, KDF
// parameters) can be unit-tested against a software key without an AndroidKeyStore present.
// Returning ByteArray rather than String is deliberate: arrays are mutable and can be zeroed after
// use, whereas a String stays in the heap until GC and may appear verbatim in a memory dump.
class VaultCrypto(
    val keystoreManager: KeystoreManager,
) {

    /** Derives the passphrase handed to SQLCipher when opening the database. */
    fun deriveDatabasePassphrase(): ByteArray =
        TODO("Phase 2: unwrap the Keystore-held key material into the SQLCipher passphrase")

    fun encrypt(plaintext: ByteArray): ByteArray =
        TODO("Phase 3: AES/GCM/NoPadding, random IV prepended to the ciphertext")

    fun decrypt(ciphertext: ByteArray): ByteArray =
        TODO("Phase 3: split the IV, verify the GCM tag, fail closed on tampering")
}
