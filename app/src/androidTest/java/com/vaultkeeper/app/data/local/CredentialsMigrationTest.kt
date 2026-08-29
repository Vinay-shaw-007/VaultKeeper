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
            .addMigrations(CredentialsMigration1To2(keystore))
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
        assertEquals(
            SECOND_PLAINTEXT,
            String(keystore.decrypt(EncryptedPayload.fromBase64String(noUrl.encryptedPassword))),
        )

        database.close()
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
        const val PASSPHRASE = "migration-test-passphrase"
        const val PLAINTEXT = "plaintext-from-version-1"
        const val SECOND_PLAINTEXT = "second-secret"

        /** Verbatim from app/schemas/...VaultDatabase/1.json, the schema version 1 exported. */
        const val CREATE_VERSION_1_TABLE = "CREATE TABLE IF NOT EXISTS `credentials` " +
            "(`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, " +
            "`username` TEXT NOT NULL, `password` TEXT NOT NULL, `url` TEXT, `notes` TEXT, " +
            "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL)"
    }
}
