package com.vaultkeeper.app.domain.model

import com.vaultkeeper.app.domain.totp.TotpKey

// LEARN: What the vault has for one entry when its password is asked for. Damaged is not
// hypothetical: each password is sealed separately with a key inside the phone's security chip, and
// one that will not open does not stop the others from opening.
//
// It is a type rather than an exception because every caller has something different and useful to
// do about it. Editing keeps the rest of the entry and asks for the password again, an export
// leaves the entry out and says so, autofill says why nothing was filled. While it was an
// exception, only one of them did anything, and the others took the app down.
//
// The notes and the one-time code key are sealed separately again, and can fail on their own. That
// does not make the entry damaged, since it can still sign somebody in, but it must be known: an
// entry saved back without its notes, because they could not be read just now, has lost them.
sealed interface StoredCredential {

    /** Which of the notes and the one-time code key are there and could not be decrypted. */
    val unreadable: Set<CredentialField>

    data class Readable(
        val credential: Credential,
        override val unreadable: Set<CredentialField> = emptySet(),
    ) : StoredCredential

    /** Everything about the entry except the password, which could not be decrypted. */
    data class Damaged(
        val summary: CredentialSummary,
        val extras: CredentialExtras = CredentialExtras(),
    ) : StoredCredential {
        override val unreadable: Set<CredentialField> get() = extras.unreadable
    }
}

/** What an entry can have besides a login. */
data class CredentialExtras(
    val notes: String = "",
    val totp: TotpKey? = null,
    /** See [StoredCredential.unreadable]. */
    val unreadable: Set<CredentialField> = emptySet(),
)
