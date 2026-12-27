package com.vaultkeeper.app.data.local

import androidx.room.Embedded
import androidx.room.Relation

// LEARN: The read shape for a credential and the group it sits in, so "which group is this in" is
// answered by the data layer once instead of by every screen that renders a header, a badge, a
// detail row or an export line. Room fills `group` with a second query keyed on group_id and
// stitches the results, which is why every DAO method returning this has to be @Transaction --
// without it the two queries could see different states of the table.
//
// The relation is many-to-one, so `group` is a single nullable value rather than a list: null is an
// ungrouped credential, and it is also what a credential becomes the instant its group is deleted,
// because the foreign key is ON DELETE SET NULL.
//
// The links are the other direction, one credential to many places, and are here because the only
// reads that return this are one entry and the whole vault for export. Lists do not carry them.
data class CredentialWithGroup(
    @Embedded val credential: CredentialEntity,
    @Relation(parentColumn = "group_id", entityColumn = "id")
    val group: GroupEntity?,
    @Relation(parentColumn = "id", entityColumn = "credential_id")
    val links: List<AutofillLinkEntity>,
)
