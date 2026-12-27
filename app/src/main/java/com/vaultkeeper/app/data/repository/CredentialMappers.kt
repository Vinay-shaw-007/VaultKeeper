package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.AutofillLinkEntity
import com.vaultkeeper.app.data.local.CredentialEntity
import com.vaultkeeper.app.data.local.CredentialSummaryWithGroup
import com.vaultkeeper.app.data.local.CredentialWithGroup
import com.vaultkeeper.app.data.local.GroupEntity
import com.vaultkeeper.app.data.local.GroupWithCount
import com.vaultkeeper.app.data.local.NewCredentialRow
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialExtras
import com.vaultkeeper.app.domain.model.CredentialField
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.model.CredentialSummary
import com.vaultkeeper.app.domain.model.StoredCredential
import com.vaultkeeper.app.domain.totp.TotpKey
import com.vaultkeeper.app.security.EncryptedPayload
import com.vaultkeeper.app.security.KeystoreManager
import java.security.GeneralSecurityException
import java.security.ProviderException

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

/** Everything but the password. Takes no KeystoreManager because there is nothing to decrypt. */
internal fun CredentialSummaryWithGroup.toDomain(): CredentialSummary = CredentialSummary(
    id = credential.id,
    siteName = credential.siteName,
    siteUrl = credential.siteUrl,
    username = credential.username,
    group = group?.toDomain(),
    createdAtEpochMillis = credential.createdAt,
    updatedAtEpochMillis = credential.updatedAt,
    hasNotes = credential.hasNotes,
    hasTotp = credential.hasTotp,
)

/** Decrypts what is sealed in the stored entry and widens the joined row into the domain model. */
internal fun CredentialWithGroup.toDomain(keystore: KeystoreManager): StoredCredential {
    val extras = credential.openExtras(keystore)
    val password = keystore.decryptOrNull(credential.encryptedPassword)
        ?: return StoredCredential.Damaged(
            CredentialSummary(
                id = credential.id,
                siteName = credential.siteName,
                siteUrl = credential.siteUrl,
                username = credential.username,
                group = group?.toDomain(),
                createdAtEpochMillis = credential.createdAt,
                updatedAtEpochMillis = credential.updatedAt,
                hasNotes = credential.encryptedNotes != null,
                hasTotp = credential.encryptedTotp != null,
            ),
            extras,
        )
    return StoredCredential.Readable(
        Credential(
            id = credential.id,
            siteName = credential.siteName,
            siteUrl = credential.siteUrl,
            username = credential.username,
            password = password,
            group = group?.toDomain(),
            createdAtEpochMillis = credential.createdAt,
            updatedAtEpochMillis = credential.updatedAt,
            links = links.map { it.toDomain() },
            notes = extras.notes,
            totp = extras.totp,
        ),
        extras.unreadable,
    )
}

/** Decrypts the notes and the one-time code key. Costs nothing for an entry that has neither. */
internal fun CredentialEntity.openExtras(keystore: KeystoreManager): CredentialExtras {
    val notes = encryptedNotes?.let(keystore::decryptOrNull)
    val totp = encryptedTotp?.let(keystore::decryptOrNull)?.let(TotpKey::parse)
    return CredentialExtras(
        notes = notes.orEmpty(),
        totp = totp,
        unreadable = buildSet {
            if (encryptedNotes != null && notes == null) add(CredentialField.NOTES)
            if (encryptedTotp != null && totp == null) add(CredentialField.ONE_TIME_CODE)
        },
    )
}

/** Three exceptions, because there are three ways for something stored not to open. */
internal fun KeystoreManager.decryptOrNull(stored: String): String? = try {
    String(decrypt(EncryptedPayload.fromBase64String(stored)))
} catch (_: GeneralSecurityException) {
    // It was sealed with another key, or it has been altered.
    null
} catch (_: ProviderException) {
    // How a Keystore reports a hardware fault, and not a GeneralSecurityException.
    null
} catch (_: IllegalArgumentException) {
    // The stored text is not a sealed payload at all.
    null
}

/**
 * Encrypts what has to be sealed and narrows the model into a storable row.
 *
 * Every call produces a different ciphertext for the same password, because the Keystore key is
 * created with randomized encryption required and so mints a fresh IV per operation. That is why
 * `encrypted_password` is never compared, searched, or used to detect "did this actually change".
 *
 * Only `group?.id` crosses back. The group's *name* is not written from here under any
 * circumstances -- it belongs to the credential_groups row that owns it, and a credential carrying
 * a name is a read convenience, never an instruction to create or rename anything.
 *
 * With [stored], the fields in [keep] are taken over from it as they are, without being opened.
 */
internal fun Credential.toEntity(
    keystore: KeystoreManager,
    stored: CredentialEntity? = null,
    keep: Set<CredentialField> = emptySet(),
): CredentialEntity = CredentialEntity(
    id = id,
    siteName = siteName,
    siteUrl = siteUrl,
    username = username,
    encryptedPassword = keystore.seal(password),
    groupId = group?.id?.takeIf { it != CredentialGroup.NO_ID },
    createdAt = createdAtEpochMillis,
    updatedAt = updatedAtEpochMillis,
    encryptedNotes = if (stored != null && CredentialField.NOTES in keep) {
        stored.encryptedNotes
    } else {
        notes.ifBlank { null }?.let(keystore::seal)
    },
    encryptedTotp = if (stored != null && CredentialField.ONE_TIME_CODE in keep) {
        stored.encryptedTotp
    } else {
        totp?.let { keystore.seal(it.toUri()) }
    },
)

private fun KeystoreManager.seal(text: String): String = encrypt(text.toByteArray()).toBase64String()

/** A row to insert, with its links. The id the links belong to is filled in by the DAO. */
internal fun Credential.toNewRow(keystore: KeystoreManager): NewCredentialRow =
    NewCredentialRow(toEntity(keystore), links.map { it.toEntity(Credential.NO_ID) })

internal fun AutofillLinkEntity.toDomain(): AutofillLink =
    AutofillLink(packageName = packageName, certificate = certificate, webHost = webHost, label = label)

internal fun AutofillLink.toEntity(credentialId: Long): AutofillLinkEntity = AutofillLinkEntity(
    credentialId = credentialId,
    packageName = packageName,
    certificate = certificate,
    webHost = webHost,
    label = label,
)

/** Groups carry nothing secret, so their mapping is a rename and nothing else. */
internal fun GroupEntity.toDomain(): CredentialGroup = CredentialGroup(id = id, name = name)

internal fun GroupWithCount.toDomain(): CredentialGroup =
    CredentialGroup(id = id, name = name, credentialCount = credentialCount)
