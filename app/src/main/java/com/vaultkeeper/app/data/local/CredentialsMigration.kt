package com.vaultkeeper.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vaultkeeper.app.security.KeystoreManager

// LEARN: What a real migration buys over fallbackToDestructiveMigration, which this replaces.
// The destructive fallback tells Room "if the stored schema does not match the code, drop every
// table and start empty". That is invisible: no crash, no warning -- the user simply opens the app
// one day and their vault is gone. It was acceptable while version 1 had never shipped and held no
// real data; it stops being acceptable the moment anyone relies on this app, and by then the change
// that triggers it will look completely routine (adding one column).
//
// LEARN: Why this migration needs a KeystoreManager, which most migrations do not. Version 1 stored
// `password` as plaintext inside the encrypted database file; version 2 stores `encrypted_password`,
// a Keystore-encrypted payload. That is a *data* transformation, not just a schema one, and SQL
// cannot do it -- there is no way to call AES-GCM from a CREATE TABLE. So the rows are read in
// Kotlin, re-encrypted one at a time, and written into the new table. Room wraps migrate() in a
// transaction, so this either completes fully or rolls back; there is no state where half the
// passwords are ciphertext and half are not.
//
// SQLite cannot rename or drop columns portably, so the standard shape is used: build the new table,
// copy into it, drop the old one, rename. The one deliberate loss is version 1's `notes` column --
// version 2 has no field for it, so there is nowhere for that data to go.
class CredentialsMigration1To2(
    private val keystore: KeystoreManager,
) : Migration(1, 2) {

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(CREATE_NEW_TABLE)

        db.query(SELECT_OLD_ROWS).use { cursor ->
            while (cursor.moveToNext()) {
                val plaintextPassword = cursor.getString(COLUMN_PASSWORD)
                db.execSQL(
                    INSERT_NEW_ROW,
                    // Explicitly Any?, not inferred: the mix of Long, String and a nullable String
                    // otherwise infers an intersection type that the compiler warns about.
                    arrayOf<Any?>(
                        cursor.getLong(COLUMN_ID),
                        cursor.getString(COLUMN_TITLE),
                        if (cursor.isNull(COLUMN_URL)) null else cursor.getString(COLUMN_URL),
                        cursor.getString(COLUMN_USERNAME),
                        keystore.encrypt(plaintextPassword.toByteArray()).toBase64String(),
                        cursor.getLong(COLUMN_CREATED_AT),
                        cursor.getLong(COLUMN_UPDATED_AT),
                    ),
                )
            }
        }

        db.execSQL("DROP TABLE `credentials`")
        db.execSQL("ALTER TABLE `credentials_new` RENAME TO `credentials`")
    }

    private companion object {
        // Must match the version 2 schema in app/schemas/...VaultDatabase/2.json exactly, or Room
        // rejects the database on the next open with an identity-hash mismatch.
        const val CREATE_NEW_TABLE = """
            CREATE TABLE IF NOT EXISTS `credentials_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `site_name` TEXT NOT NULL,
                `site_url` TEXT,
                `username` TEXT NOT NULL,
                `encrypted_password` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL
            )
        """

        const val SELECT_OLD_ROWS = "SELECT `id`, `title`, `url`, `username`, `password`, " +
            "`created_at`, `updated_at` FROM `credentials`"

        const val INSERT_NEW_ROW = "INSERT INTO `credentials_new` (`id`, `site_name`, `site_url`, " +
            "`username`, `encrypted_password`, `created_at`, `updated_at`) VALUES (?, ?, ?, ?, ?, ?, ?)"

        const val COLUMN_ID = 0
        const val COLUMN_TITLE = 1
        const val COLUMN_URL = 2
        const val COLUMN_USERNAME = 3
        const val COLUMN_PASSWORD = 4
        const val COLUMN_CREATED_AT = 5
        const val COLUMN_UPDATED_AT = 6
    }
}

// LEARN: The other kind of migration, and the contrast with the one above is the lesson. Version 3
// adds `group_name`, which is a pure schema change: no existing value has to be read, rewritten or
// re-encrypted, so there is no KeystoreManager here and nothing that could half-apply.
//
// ADD COLUMN is the one ALTER SQLite has always supported portably, which is why this is a single
// statement while 1-to-2 had to build a new table, copy every row through Kotlin, drop the old one
// and rename. Adding a column is cheap; renaming or dropping one is not.
//
// The column is nullable with no DEFAULT, and that is what "every existing credential is
// ungrouped" means in SQL. It also has to match CredentialEntity exactly -- a NOT NULL here, or a
// DEFAULT '' to avoid nulls, would leave Room comparing this table against a schema that permits
// null and refusing to open the database on the next launch.
class CredentialsMigration2To3 : Migration(2, 3) {

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `credentials` ADD COLUMN `group_name` TEXT")
    }
}

// LEARN: The third kind of migration -- neither a pure schema change like 2-to-3 nor a data
// re-encryption like 1-to-2, but a normalisation: the group *name* repeated on every credential
// becomes a row of its own, and the credential keeps a foreign key to it.
//
// It has to move data without losing any, so the groups are seeded from what the vault already
// holds: SELECT DISTINCT over group_name means every group a user made under the old design is
// still there afterwards, with the same credentials in it. Nothing is invented and nothing is
// dropped.
//
// The create-copy-drop-rename shape is back, and this time it is unavoidable for a second reason:
// a foreign key cannot be added to an existing table by ALTER TABLE in SQLite, so the constraint
// can only appear on a table built with it. Room wraps migrate() in a transaction, so the vault is
// either fully on version 4 or untouched.
class CredentialsMigration3To4 : Migration(3, 4) {

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(CREATE_GROUPS_TABLE)
        db.execSQL(CREATE_GROUPS_NAME_INDEX)

        // Every group the old design left behind, each becoming exactly one row.
        db.execSQL(SEED_GROUPS, arrayOf<Any?>(System.currentTimeMillis()))

        db.execSQL(CREATE_NEW_CREDENTIALS)
        db.execSQL(COPY_CREDENTIALS)
        db.execSQL("DROP TABLE `credentials`")
        db.execSQL("ALTER TABLE `credentials_new` RENAME TO `credentials`")
        db.execSQL(CREATE_CREDENTIALS_GROUP_INDEX)
    }

    private companion object {
        const val CREATE_GROUPS_TABLE = """
            CREATE TABLE IF NOT EXISTS `credential_groups` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `created_at` INTEGER NOT NULL
            )
        """

        const val CREATE_GROUPS_NAME_INDEX =
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_credential_groups_name` " +
                "ON `credential_groups` (`name`)"

        const val SEED_GROUPS = "INSERT INTO `credential_groups` (`name`, `created_at`) " +
            "SELECT DISTINCT `group_name`, ? FROM `credentials` " +
            "WHERE `group_name` IS NOT NULL AND `group_name` != ''"

        const val CREATE_NEW_CREDENTIALS = """
            CREATE TABLE IF NOT EXISTS `credentials_new` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `site_name` TEXT NOT NULL,
                `site_url` TEXT,
                `username` TEXT NOT NULL,
                `encrypted_password` TEXT NOT NULL,
                `group_id` INTEGER,
                `created_at` INTEGER NOT NULL,
                `updated_at` INTEGER NOT NULL,
                FOREIGN KEY(`group_id`) REFERENCES `credential_groups`(`id`)
                    ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """

        const val COPY_CREDENTIALS = """
            INSERT INTO `credentials_new`
                (`id`, `site_name`, `site_url`, `username`, `encrypted_password`, `group_id`,
                 `created_at`, `updated_at`)
            SELECT c.`id`, c.`site_name`, c.`site_url`, c.`username`, c.`encrypted_password`,
                   (SELECT g.`id` FROM `credential_groups` g WHERE g.`name` = c.`group_name`),
                   c.`created_at`, c.`updated_at`
            FROM `credentials` c
        """

        const val CREATE_CREDENTIALS_GROUP_INDEX =
            "CREATE INDEX IF NOT EXISTS `index_credentials_group_id` ON `credentials` (`group_id`)"
    }
}
