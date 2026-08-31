package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.CredentialEntity
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.security.EncryptedPayload
import com.vaultkeeper.app.security.KeystoreManager

// LEARN: Why these live in `data` and not next to the domain model. They reference
// CredentialEntity, a Room type; putting them in domain/model would make the domain layer import
// the data layer and invert the dependency arrow the whole package layout exists to enforce.
// Domain must stay compilable with no Room on the classpath -- that is what keeps use-case tests
// free of an emulator. `data` already depends on `domain`, so the mapping belongs on this side.
//
// LEARN: Why encryption happens here in the repository layer, not in the ViewModel or the DAO.
// The DAO is generated SQL and has no place to hold a key. The ViewModel is the tempting spot and
// the wrong one: encrypting there would mean every screen that writes a credential has to remember
// to do it, and the day one forgets, a plaintext password lands in a database column with no
// compiler error to catch it -- the DAO would accept the String happily. It would also multiply
// the number of classes holding a KeystoreManager, spread key handling across the layer that is
// recreated on every rotation, and make the repository's own contract a lie, since callers could
// no longer tell whether what they received was encrypted. Doing it in the one class that owns
// the entity-to-domain boundary means there is exactly one path in and one path out.

/** Decrypts the stored password and widens the row into the domain model. */
internal fun CredentialEntity.toDomain(keystore: KeystoreManager): Credential = Credential(
    id = id,
    siteName = siteName,
    siteUrl = siteUrl,
    username = username,
    password = String(keystore.decrypt(EncryptedPayload.fromBase64String(encryptedPassword))),
    group = group,
    createdAtEpochMillis = createdAt,
    updatedAtEpochMillis = updatedAt,
)

/**
 * Encrypts the password and narrows the model into a storable row.
 *
 * Every call produces a different ciphertext for the same password, because the Keystore key is
 * created with randomized encryption required and so mints a fresh IV per operation. That is why
 * `encrypted_password` is never compared, searched, or used to detect "did this actually change".
 */
internal fun Credential.toEntity(keystore: KeystoreManager): CredentialEntity = CredentialEntity(
    id = id,
    siteName = siteName,
    siteUrl = siteUrl,
    username = username,
    encryptedPassword = keystore.encrypt(password.toByteArray()).toBase64String(),
    group = group,
    createdAt = createdAtEpochMillis,
    updatedAt = updatedAtEpochMillis,
)
