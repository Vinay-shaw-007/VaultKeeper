package com.vaultkeeper.app.domain.model

// LEARN: The shared vocabulary every layer agrees on. It deliberately imports nothing from
// Android or Room, which is what lets use-cases run in plain JVM unit tests with no emulator
// and no Robolectric. Storage details (column names, @Entity, autoGenerate) stay in
// CredentialEntity, so a schema migration changes one mapper instead of rippling into UI code.
//
// `password` is plaintext here and ciphertext in CredentialEntity, and that asymmetry is the whole
// point of keeping two types: the boundary where decryption happens is a compile-time fact rather
// than a convention someone has to remember. Note it is a String, not a CharArray -- Compose text
// state, Room and the clipboard all deal in Strings, so a CharArray would be copied into one
// within microseconds and merely look more careful than it is. The real protections are that this
// value is never persisted in this form and never held past a screen's lifetime.
data class Credential(
    val id: Long = NO_ID,
    val siteName: String,
    val siteUrl: String? = null,
    val username: String,
    val password: String,
    val createdAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
) {

    /** What the list shows as the heading: the name if there is one, else the URL. */
    val displayName: String
        get() = siteName.ifBlank { siteUrl.orEmpty().ifBlank { username } }

    companion object {
        /** Id assigned to a credential that has not been persisted yet. */
        const val NO_ID: Long = 0L
    }
}
