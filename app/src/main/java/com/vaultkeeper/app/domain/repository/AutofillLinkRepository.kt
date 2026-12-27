package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import kotlinx.coroutines.flow.Flow

// LEARN: Which logins have been used where. Apart from CredentialRepository because the two are
// asked by different people: that one is about what is in an entry, and this one is about one small
// fact attached to it, which only autofill and the entry's own page ever need.
//
// Links are also written by CredentialRepository, when an entry arrives with some already on it from
// an import or a login that has just been saved. That has to be the same database transaction as the
// entry itself, so it cannot be a second call through here.
interface AutofillLinkRepository {

    /** Everywhere the login with this id is remembered for. */
    fun observe(credentialId: Long): Flow<List<AutofillLink>>

    /** The ids of the logins remembered for [target]. */
    suspend fun linkedTo(target: AutofillTarget): Set<Long>

    /** Remembering the same place twice changes nothing. */
    suspend fun add(credentialId: Long, link: AutofillLink)

    /**
     * Fills in what was missing, now that the login has been picked in the app [link] is to.
     *
     * That is the first moment Android lets this app see that one. Its certificate goes into the
     * link, and its name replaces the package name, in the link and as the name of the login, if that
     * is all there was to call it by. Does nothing where nothing was missing.
     */
    suspend fun recognise(credentialId: Long, link: AutofillLink)

    suspend fun remove(credentialId: Long, link: AutofillLink)
}
