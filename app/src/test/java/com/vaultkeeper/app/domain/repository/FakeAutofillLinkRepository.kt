package com.vaultkeeper.app.domain.repository

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory [AutofillLinkRepository]. It matches through the same [AutofillLink.leadsTo] as the real
 * one, and does not imitate links disappearing with their credential: that is the schema's doing and
 * is proved on a device in VaultSchemaTest.
 */
class FakeAutofillLinkRepository : AutofillLinkRepository {

    val stored = MutableStateFlow<Set<Pair<Long, AutofillLink>>>(emptySet())

    override fun observe(credentialId: Long): Flow<List<AutofillLink>> =
        stored.map { all -> all.filter { it.first == credentialId }.map { it.second } }

    override suspend fun linkedTo(target: AutofillTarget): Set<Long> =
        stored.value.filter { it.second.leadsTo(target) }.mapTo(mutableSetOf()) { it.first }

    override suspend fun add(credentialId: Long, link: AutofillLink) {
        stored.value += credentialId to link
    }

    override suspend fun recognise(credentialId: Long, link: AutofillLink) {
        stored.value = stored.value.mapTo(mutableSetOf()) { (id, known) ->
            id to if (id == credentialId && known.copy(certificate = link.certificate, label = link.label) == link) link else known
        }
    }

    override suspend fun remove(credentialId: Long, link: AutofillLink) {
        stored.value -= credentialId to link
    }
}
