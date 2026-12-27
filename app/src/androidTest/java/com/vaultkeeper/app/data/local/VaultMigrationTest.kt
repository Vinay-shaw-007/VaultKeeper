package com.vaultkeeper.app.data.local

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens a vault made by an older release with this one.
 *
 * This is the test that stands between a schema change and somebody's passwords. There is no
 * destructive fallback, so a migration that is missing or wrong leaves them with a vault that will
 * not open, and this is where that has to be found out.
 *
 * The old database is built from the statements in the exported schema, app/schemas/.../<n>.json,
 * which Room's Gradle plugin puts into the test app. Those are what that release really ran. SQL
 * typed out again here would only prove that the test agrees with itself.
 */
@RunWith(AndroidJUnit4::class)
class VaultMigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun aVaultFromTheFirstReleaseOpensWithEverythingInIt() = runBlocking {
        createVersion(1) { database ->
            database.execSQL("INSERT INTO credential_groups (id, name, created_at) VALUES (3, 'Work', 10)")
            database.execSQL(
                "INSERT INTO credentials (id, site_name, site_url, username, encrypted_password, " +
                    "group_id, created_at, updated_at) VALUES " +
                    "(7, 'GitHub', 'https://github.com', 'alice', 'sealed-1', 3, 100, 200), " +
                    "(9, 'Wifi', NULL, 'home', 'sealed-2', NULL, 300, 400)",
            )
        }

        val database = openWithThisVersion()

        assertEquals(
            listOf(
                CredentialEntity(7, "GitHub", "https://github.com", "alice", "sealed-1", 3, 100, 200),
                CredentialEntity(9, "Wifi", null, "home", "sealed-2", null, 300, 400),
            ),
            database.credentialDao().getAll().map { it.credential },
        )
        assertEquals("Work", database.credentialDao().getById(7)?.group?.name)

        // And what the new version added works on the old rows.
        database.autofillLinkDao()
            .insert(AutofillLinkEntity(7, "com.github.android", "certificate", "", "GitHub"))
        assertEquals(1, database.credentialDao().getById(7)?.links?.size)
        database.credentialDao().deleteById(7)
        assertEquals(0, database.autofillLinkDao().find("com.github.android", "").size)
        database.close()
    }

    @Test
    fun aVaultWithRememberedPlacesGetsRoomForNotesAndCodes() = runBlocking {
        createVersion(2) { database ->
            database.execSQL(
                "INSERT INTO credentials (id, site_name, site_url, username, encrypted_password, " +
                    "group_id, created_at, updated_at) VALUES " +
                    "(7, 'GitHub', NULL, 'alice', 'sealed-1', NULL, 100, 200)",
            )
            database.execSQL(
                "INSERT INTO autofill_links (credential_id, package_name, certificate, web_host, label) " +
                    "VALUES (7, 'com.github.android', 'certificate', '', 'GitHub')",
            )
        }

        val database = openWithThisVersion()
        val dao = database.credentialDao()

        val stored = dao.getById(7)!!
        assertEquals(1, stored.links.size)
        // Neither is there, and not an empty text that would have to be decrypted to find that out.
        assertNull(stored.credential.encryptedNotes)
        assertFalse(dao.getSummaries().single().credential.hasTotp)

        dao.update(stored.credential.copy(encryptedNotes = "sealed-2", encryptedTotp = "sealed-3"))
        assertEquals("sealed-3", dao.getById(7)?.credential?.encryptedTotp)
        assertEquals("sealed-1", dao.getEncryptedPassword(7))
        assertTrue(dao.getSummaries().single().credential.run { hasNotes && hasTotp })
        // Writing the entry did not take its remembered places with it.
        assertEquals(1, dao.getById(7)?.links?.size)
        database.close()
    }

    private fun openWithThisVersion() = Room.databaseBuilder(context, VaultDatabase::class.java, TEST_DB)
        .openHelperFactory(SupportOpenHelperFactory(PASSPHRASE.toByteArray()))
        .build()

    /** Creates the database the way the release with this schema [version] did. */
    private fun createVersion(version: Int, fill: (SupportSQLiteDatabase) -> Unit) {
        val file = "${VaultDatabase::class.java.canonicalName}/$version.json"
        val schema = JSONObject(
            instrumentation.context.assets.open(file).bufferedReader().use { it.readText() },
        ).getJSONObject("database")

        val statements = buildList {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                add(entity.getString("createSql").replace(TABLE_NAME, table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    add(indices.getJSONObject(j).getString("createSql").replace(TABLE_NAME, table))
                }
            }
            // Includes the fingerprint of the schema, which is what Room checks on opening.
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) add(setup.getString(i))
        }

        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) = statements.forEach(db::execSQL)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        SupportOpenHelperFactory(PASSPHRASE.toByteArray())
            .create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(TEST_DB)
                    .callback(callback)
                    .build(),
            )
            .use { fill(it.writableDatabase) }
    }

    private companion object {
        const val TEST_DB = "migration-test.db"
        const val PASSPHRASE = "migration-test-passphrase"

        /** How the exported schema writes the name of the table. */
        const val TABLE_NAME = "\${TABLE_NAME}"
    }
}
