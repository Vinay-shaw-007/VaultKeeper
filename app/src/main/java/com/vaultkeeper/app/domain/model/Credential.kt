package com.vaultkeeper.app.domain.model

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.totp.TotpKey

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
    override val id: Long = NO_ID,
    override val siteName: String,
    override val siteUrl: String? = null,
    override val username: String,
    val password: String,
    /**
     * The group this credential is filed under, or null for ungrouped.
     *
     * LEARN: The whole group, not just its id, because four separate places -- the section headers,
     * the card badge, the detail row and the export writer -- all need its *name*, and resolving an
     * id against a separately observed list in each of them is four chances to get it wrong. The
     * data layer joins it on once instead.
     *
     * Only the id is written back. A credential cannot create a group by carrying an unsaved one:
     * groups are made on the manage screen, and the write path takes `group?.id` and ignores the
     * name entirely. That is deliberate -- it is what stops the old behaviour, where typing a name
     * into the credential form quietly invented a group, from coming back through another door.
     */
    override val group: CredentialGroup? = null,
    override val createdAtEpochMillis: Long = 0L,
    override val updatedAtEpochMillis: Long = 0L,
    /**
     * The apps and websites this login is remembered for.
     *
     * Here so that they travel with it, out through an export and in through an import. They are
     * written when a credential is added and ignored when one is updated: saving an edit must not
     * be able to forget them, and changing them goes through AutofillLinkRepository.
     */
    val links: List<AutofillLink> = emptyList(),
    /** Anything else worth keeping with the login. Often recovery codes, so sealed like the password. */
    val notes: String = "",
    /** The key its one-time codes are made from, or null if it has none. */
    val totp: TotpKey? = null,
) : CredentialInfo {

    companion object {
        /** Id assigned to a credential that has not been persisted yet. */
        const val NO_ID: Long = 0L
    }
}
