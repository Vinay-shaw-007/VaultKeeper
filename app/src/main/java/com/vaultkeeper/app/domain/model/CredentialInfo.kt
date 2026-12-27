package com.vaultkeeper.app.domain.model

// LEARN: Everything there is to know about a credential except what is sealed, as an interface so
// that code which must never see one can say so in its signature. Matching, sorting, filtering and
// the autofill rules all take this type: they accept either class below, and none of them can reach
// a password even by mistake, because the type they hold does not have one.
sealed interface CredentialInfo {
    val id: Long
    val siteName: String
    val siteUrl: String?
    val username: String

    /** The group this credential is filed under, or null for ungrouped. See [Credential.group]. */
    val group: CredentialGroup?
    val createdAtEpochMillis: Long
    val updatedAtEpochMillis: Long

    /** What the list shows as the heading: the name if there is one, else the URL. */
    val displayName: String
        get() = siteName.ifBlank { siteUrl.orEmpty().ifBlank { username } }

    /**
     * [displayName] with the account beside it, for a sentence that has to single out one entry.
     * Two accounts on one site is normal, and "GitHub" would then name both.
     */
    val fullName: String
        get() = if (username.isBlank() || username == displayName) displayName else "$displayName ($username)"
}

/**
 * A credential as every list, search and match sees it.
 *
 * What the repository returns whenever it returns more than one, because decrypting a password is
 * slow by design -- see CredentialSummaryRow for the measurement. [Credential] is the version with
 * the password in it, and is fetched one at a time, when someone has asked to see or use it.
 */
data class CredentialSummary(
    override val id: Long,
    override val siteName: String,
    override val siteUrl: String? = null,
    override val username: String,
    override val group: CredentialGroup? = null,
    override val createdAtEpochMillis: Long = 0L,
    override val updatedAtEpochMillis: Long = 0L,
    /** Whether there are notes to ask for, so a screen can leave room for them. */
    val hasNotes: Boolean = false,
    /** Whether it has one-time codes. */
    val hasTotp: Boolean = false,
) : CredentialInfo
