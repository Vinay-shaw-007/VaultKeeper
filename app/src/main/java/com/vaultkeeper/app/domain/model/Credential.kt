package com.vaultkeeper.app.domain.model

// LEARN: The shared vocabulary every layer agrees on. It deliberately imports nothing from
// Android or Room, which is what lets use-cases run in plain JVM unit tests with no emulator
// and no Robolectric. Storage details (column names, @Entity, autoGenerate) stay in
// CredentialEntity, so a schema migration changes one mapper instead of rippling into UI code.
// Note `password` is a String here only for the scaffold; a real vault should hold it in a
// CharArray it can zero out, since Strings linger in the heap until GC. That is a Phase-3 change.
data class Credential(
    val id: Long = NO_ID,
    val title: String,
    val username: String,
    val password: String,
    val url: String? = null,
    val notes: String? = null,
    val createdAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
) {
    companion object {
        /** Id assigned to a credential that has not been persisted yet. */
        const val NO_ID: Long = 0L
    }
}
