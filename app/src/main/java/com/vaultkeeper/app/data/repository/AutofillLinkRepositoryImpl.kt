package com.vaultkeeper.app.data.repository

import com.vaultkeeper.app.data.local.VaultConnection
import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.place
import com.vaultkeeper.app.domain.repository.AutofillLinkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// LEARN: Nothing here is sealed with the Keystore the way passwords are, and that is a choice. Which
// apps somebody uses is private, but no more so than the site names and usernames in the next table,
// and it gets what they get: the whole file is encrypted, and is closed while the vault is locked.
class AutofillLinkRepositoryImpl(private val vault: VaultConnection) : AutofillLinkRepository {

    override fun observe(credentialId: Long): Flow<List<AutofillLink>> =
        vault.observe { it.autofillLinkDao().observe(credentialId) }
            .map { rows -> rows.map { it.toDomain() } }

    override suspend fun linkedTo(target: AutofillTarget): Set<Long> {
        val place = target.place ?: return emptySet()
        return vault.use { it.autofillLinkDao().find(place.packageName, place.webHost) }
            .filter { it.toDomain().leadsTo(target) }
            .mapTo(mutableSetOf()) { it.credentialId }
    }

    override suspend fun add(credentialId: Long, link: AutofillLink) =
        vault.use { it.autofillLinkDao().insert(link.toEntity(credentialId)) }

    override suspend fun recognise(credentialId: Long, link: AutofillLink) {
        if (link.isWebsite || link.certificate.isEmpty()) return
        vault.use { it.autofillLinkDao().recognise(link.toEntity(credentialId)) }
    }

    override suspend fun remove(credentialId: Long, link: AutofillLink) = vault.use {
        it.autofillLinkDao().delete(credentialId, link.packageName, link.certificate, link.webHost)
    }
}
