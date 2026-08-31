package com.vaultkeeper.app.domain.model

// LEARN: A group is a first-class record the user creates, not a label that exists only while some
// credential happens to carry it. That distinction is the whole feature: you make a bucket, and it
// waits for you, empty, until you file something into it.
//
// [credentialCount] is derived rather than stored -- it is a COUNT in the query that loads these,
// never a number kept in step by hand. A cached count is a number that goes wrong the first time a
// credential is deleted by a path that forgot to decrement it, and the failure is silent.
data class CredentialGroup(
    val id: Long = NO_ID,
    val name: String,
    val credentialCount: Int = 0,
) {
    companion object {
        /** Id assigned to a group that has not been persisted yet. */
        const val NO_ID: Long = 0L
    }
}
