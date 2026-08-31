package com.vaultkeeper.app.data.local

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vaultkeeper.app.security.AndroidKeystoreKeyProvider
import com.vaultkeeper.app.security.EncryptedPayload
import com.vaultkeeper.app.security.KeystoreManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the version 1 to 2 migration preserves data instead of destroying it.
 *
 * A migration that has never been executed is a guess, and the failure mode of a wrong one is
 * silent data loss -- for a password manager, the user's entire vault. So this builds a real
 * version 1 database through SQLCipher exactly as the app would have written it, then opens it
 * with the *production* Room configuration and reads it back through the real DAO.
 *
 * Opening through Room is the important part: Room compares the migrated tables against the schema
 * generated from CredentialEntity and throws if a column name, type or nullability drifted. So a
 * CREATE TABLE in the migration that disagrees with the entity fails here, not on a user's device.
 *
 * androidx.room:room-testing's MigrationTestHelper would normally do this, but it is unusable in
 * this project: room-migration needs kotlinx-serialization 1.8.1 to read the schema JSON, while
 * navigation-compose pins the core artifact to `strictly 1.7.3`, and the mismatch throws
 * AbstractMethodError inside the helper. Driving the real database avoids that dependency entirely
 * and tests the production open path rather than a test harness's imitation of it.
 */
@RunWith(AndroidJUnit4::class)
class CredentialsMigrationTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    // A throwaway alias, so the test never touches the real vault master key.
    private val keyProvider = AndroidKeystoreKeyProvider(alias = "migration_test_key")
    private val keystore = KeystoreManager(keyProvider)

    @Before
    fun setUp() {
        // Normally done in VaultKeeperApplication.onCreate; repeated calls are a no-op.
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB)
        keyProvider.deleteKey()
    }

    /** Writes a database in the exact shape version 1 shipped, including plaintext passwords. */
    private fun createVersion1Database() {
        val helper = SupportOpenHelperFactory(PASSPHRASE.toByteArray()).create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(TEST_DB)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(CREATE_VERSION_1_TABLE)
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                })
                .build(),
        )

        helper.writableDatabase.use { db ->
            db.execSQL(
                "INSERT INTO credentials " +
                    "(id, title, username, password, url, notes, created_at, updated_at) VALUES " +
                    "(1, 'GitHub', 'vinaydev', '$PLAINTEXT', 'https://github.com', 'a note', 100, 200)," +
                    "(2, 'No URL', 'someone', '$SECOND_PLAINTEXT', NULL, NULL, 300, 400)"
            )
        }
        helper.close()
    }

    private fun openMigratedDatabase(): VaultDatabase =
        Room.databaseBuilder(context, VaultDatabase::class.java, TEST_DB)
            .openHelperFactory(SupportOpenHelperFactory(PASSPHRASE.toByteArray()))
            .addMigrations(CredentialsMigration1To2(keystore), CredentialsMigration2To3())
            .build()

    @Test
    fun migratingFromVersion1PreservesEveryRowAndEncryptsThePasswords() = runBlocking {
        createVersion1Database()

        // Room runs the migration on first access, then validates the resulting schema.
        val database = openMigratedDatabase()
        val rows = database.credentialDao().observeAll().first()

        assertEquals("both rows should survive the migration", 2, rows.size)

        val github = rows.single { it.id == 1L }
        // title -> site_name and url -> site_url: renamed, not lost.
        assertEquals("GitHub", github.siteName)
        assertEquals("https://github.com", github.siteUrl)
        assertEquals("vinaydev", github.username)
        assertEquals(100L, github.createdAt)
        assertEquals(200L, github.updatedAt)

        assertNotEquals(
            "the password is still plaintext after migrating",
            PLAINTEXT,
            github.encryptedPassword,
        )
        assertEquals(
            "the migrated password must decrypt back to the original",
            PLAINTEXT,
            String(keystore.decrypt(EncryptedPayload.fromBase64String(github.encryptedPassword))),
        )

        val noUrl = rows.single { it.id == 2L }
        // A null url must stay null rather than becoming "null" or an empty string.
        assertNull(noUrl.siteUrl)
        // Room ran 1-to-2 and then 2-to-3 in sequence to reach the current version, so these rows
        // have been through the group column being added: pre-group credentials are ungrouped.
        assertNull("a credential from version 1 cannot have a group", github.group)
        assertNull(noUrl.group)
        assertEquals(
            SECOND_PLAINTEXT,
            String(keystore.decrypt(EncryptedPayload.fromBase64String(noUrl.encryptedPassword))),
        )

        database.close()
    }

    /** Writes a database in the exact shape version 2 shipped: encrypted password, no group. */
    private fun createVersion2Database() {
        val helper = SupportOpenHelperFactory(PASSPHRASE.toByteArray()).create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(TEST_DB)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL(CREATE_VERSION_2_TABLE)
                    }

                    override fun onUpgrade(
                        db: androidx.sqlite.db.SupportSQLiteDatabase,
                        oldVersion: Int,
                        newVersion: Int,
                    ) = Unit
                })
                .build(),
        )

        helper.writableDatabase.use { db ->
            db.execSQL(
                "INSERT INTO credentials " +
                    "(id, site_name, site_url, username, encrypted_password, created_at, updated_at) VALUES " +
                    "(1, 'GitHub', 'https://github.com', 'vinaydev', '$STORED_PAYLOAD', 100, 200)," +
                    "(2, 'No URL', NULL, 'someone', '$STORED_PAYLOAD', 300, 400)"
            )
        }
        helper.close()
    }

    /**
     * The 2-to-3 migration, which adds `group_name` and nothing else.
     *
     * Worth its own test even though the migration is one statement, because the failure it guards
     * against is not the SQL being wrong -- it is the SQL disagreeing with CredentialEntity. Room
     * validates the migrated table against the schema it generates from the entity, so a NOT NULL
     * or a DEFAULT added here out of tidiness would be caught on this line rather than on a device.
     */
    @Test
    fun migratingFromVersion2AddsTheGroupColumnAndLeavesEveryRowUngrouped() =
        runBlocking {
            createVersion2Database()

            val database = openMigratedDatabase()
            val dao = database.credentialDao()
            val rows = dao.observeAll().first()

            assertEquals("both rows should survive the migration", 2, rows.size)
            rows.forEach { assertNull("version 2 had no group to carry across", it.group) }

            // The stored ciphertext is not re-encrypted or otherwise touched: unlike 1-to-2, this
            // migration transforms no data.
            assertEquals(STORED_PAYLOAD, rows.single { it.id == 1L }.encryptedPassword)

            // Writing to the new column proves ALTER TABLE produced a real column, not something
            // Room merely tolerates because nothing ever put a value in it.
            dao.update(rows.single { it.id == 1L }.copy(group = "Production"))
            assertEquals(listOf("Production"), dao.observeGroups().first())

            database.close()
        }

    private companion object {
        const val TEST_DB = "migration-test.db"
        const val PASSPHRASE = "migration-test-passphrase"
        const val PLAINTEXT = "plaintext-from-version-1"
        const val SECOND_PLAINTEXT = "second-secret"

        /** Stands in for a Keystore payload; 2-to-3 never reads it, so it need not decrypt. */
        const val STORED_PAYLOAD = "payload-written-by-version-2"

        /** Verbatim from app/schemas/...VaultDatabase/2.json, the schema version 2 exported. */
        const val CREATE_VERSION_2_TABLE = "CREATE TABLE IF NOT EXISTS `credentials` " +
            "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `site_name` TEXT NOT NULL, " +
            "`site_url` TEXT, `username` TEXT NOT NULL, `encrypted_password` TEXT NOT NULL, " +
            "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)"

        /** Verbatim from app/schemas/...VaultDatabase/1.json, the schema version 1 exported. */
        const val CREATE_VERSION_1_TABLE = "CREATE TABLE IF NOT EXISTS `credentials` " +
            "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, " +
            "`username` TEXT NOT NULL, `password` TEXT NOT NULL, `url` TEXT, `notes` TEXT, " +
            "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)"
    }
}
