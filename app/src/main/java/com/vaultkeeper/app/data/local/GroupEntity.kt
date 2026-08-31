package com.vaultkeeper.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// LEARN: A group is a row now, not a name repeated on every credential that belongs to it. That is
// what makes a group something the user *creates* rather than a side effect of typing: it exists
// from the moment it is inserted, with nothing filed under it yet, and it survives until it is
// deliberately deleted. The previous shape could not express an empty group at all -- a group was
// only as real as the credentials still carrying its name.
//
// The unique index on `name` is a backstop, not the whole rule. It rejects an exact repeat, but
// SQLite's default collation is case-sensitive, so "Banking" and "banking" would both fit under it.
// CredentialGroups.canonicalise is what actually stops that pair, in domain, where the same rule
// also serves import. Room's @Index cannot express COLLATE NOCASE, which is why the check has to
// live above the database rather than in it.
@Entity(
    tableName = GroupEntity.TABLE_NAME,
    indices = [Index(value = ["name"], unique = true)],
)
data class GroupEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
) {
    companion object {
        const val TABLE_NAME: String = "credential_groups"
    }
}
