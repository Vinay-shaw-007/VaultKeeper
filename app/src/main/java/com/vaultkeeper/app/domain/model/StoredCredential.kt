package com.vaultkeeper.app.domain.model

// LEARN: What the vault has for one entry when its password is asked for. Damaged is not
// hypothetical: each password is sealed separately with a key inside the phone's security chip, and
// one that will not open does not stop the others from opening.
//
// It is a type rather than an exception because every caller has something different and useful to
// do about it. Editing keeps the rest of the entry and asks for the password again, an export
// leaves the entry out and says so, autofill says why nothing was filled. While it was an
// exception, only one of them did anything, and the others took the app down.
sealed interface StoredCredential {

    data class Readable(val credential: Credential) : StoredCredential

    /** Everything about the entry except the password, which could not be decrypted. */
    data class Damaged(val summary: CredentialSummary) : StoredCredential
}
