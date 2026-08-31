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
    /**
     * The group this credential belongs to, or null for ungrouped.
     *
     * LEARN: A plain nullable String, not an id pointing into a groups table, and that choice was
     * made for the export format. Ids are deliberately dropped when a vault is written to a file
     * (see ExportPayload) because a row number means nothing on the importing device -- a group id
     * would be exactly the same kind of number, so a groups table would force import to reconcile
     * two devices' id spaces before a single credential could land. A name travels as itself.
     *
     * The cost is real and accepted: a group exists only as long as something is in it, so there
     * are no empty groups, and renaming one is an UPDATE across every row that carries the name
     * rather than an edit to a single row. For grouping a vault by environment that is the cheaper
     * side of the trade.
     */
    val group: String? = null,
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
