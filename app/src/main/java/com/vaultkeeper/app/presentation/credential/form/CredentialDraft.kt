package com.vaultkeeper.app.presentation.credential.form

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget

/**
 * A login that arrives already filled in, because it has just been used somewhere else.
 *
 * [target] is where, and [link] is what to remember it by, or null when its address is enough.
 */
data class CredentialDraft(
    val siteName: String,
    val siteUrl: String,
    val username: String,
    val password: String,
    val target: AutofillTarget,
    val link: AutofillLink?,
)
