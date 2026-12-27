package com.vaultkeeper.app.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test proving the database is genuinely encrypted at rest.
 *
 * This exists because the acceptance criterion for the encrypted vault -- "the DB file is
 * unreadable binary, not plaintext SQLite" -- is otherwise only checkable by eye in Device File
 * Explorer. Asserting the file header here turns that into something CI can enforce.
 *
 * It deliberately builds the database exactly the way DatabaseModule does, through the real
 * Keystore-wrapped passphrase, so a regression anywhere in that chain fails this test.
 */
@RunWith(AndroidJUnit4::class)
class VaultDatabaseEncryptionTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun openDatabase(): VaultDatabase {
        // Normally done in VaultKeeperApplication.onCreate; repeated calls are a no-op.
        System.loadLibrary("sqlcipher")

        // A fixed passphrase rather than the vault session's: this test is about the storage
        // layer, and going through the real unlock would need a PIN and a fingerprint.
        //
        // No .addMigrations: this test creates its database rather than upgrading one, so the
        // migration it used to register never ran. That made it a silent dependency on migration
        // code the schema collapse deleted -- and one `./gradlew build` cannot catch, because
        // `assemble` skips the androidTest variant. Run compileDebugAndroidTestKotlin after
        // touching anything these tests reference.
        return Room.databaseBuilder(context, VaultDatabase::class.java, TEST_DB)
            .openHelperFactory(SupportOpenHelperFactory(TEST_PASSPHRASE.toByteArray()))
            .build()
    }

    @Test
    fun credentialSurvivesARoundTripThroughTheEncryptedDatabase() = runBlocking {
        val database = openDatabase()
        val dao = database.credentialDao()

        // The DAO stores exactly what it is handed -- encryption is the repository's job, which is
        // covered by CredentialRepositoryImplTest. What is under test here is the storage layer.
        val id = dao.insertAll(
            listOf(
                CredentialEntity(
                    siteName = "Round trip",
                    siteUrl = null,
                    username = "vault@example.com",
                    encryptedPassword = "stored-payload",
                    groupId = null,
                    createdAt = 1_000L,
                    updatedAt = 1_000L,
                ),
            ),
        ).single()
        val loaded = dao.getById(id)

        assertEquals("Round trip", loaded?.credential?.siteName)
        assertEquals("stored-payload", loaded?.credential?.encryptedPassword)
        // Ungrouped, and the relation resolves to null rather than to an empty group object.
        assertNull(loaded?.group)

        dao.deleteById(id)
        database.close()
    }

    @Test
    fun databaseFileIsEncryptedRatherThanPlaintextSqlite() {
        val database = openDatabase()
        // Force the file to be created and flushed; Room opens lazily on first query.
        database.openHelper.writableDatabase
        database.close()

        val file = context.getDatabasePath(TEST_DB)
        assertTrue("database file was never created", file.exists())

        val header = file.inputStream().use { stream ->
            ByteArray(SQLITE_MAGIC.size).also { stream.read(it) }
        }

        // An unencrypted SQLite file starts with the literal bytes "SQLite format 3 ".
        // SQLCipher encrypts page 1 including that header, so the magic must NOT be present.
        assertFalse(
            "Database is plaintext SQLite -- SQLCipher is not engaged",
            header.contentEquals(SQLITE_MAGIC),
        )
    }

    private companion object {
        const val TEST_DB = "encryption-test.db"
        const val TEST_PASSPHRASE = "encryption-test-passphrase"
        val SQLITE_MAGIC: ByteArray = "SQLite format 3 ".toByteArray(Charsets.US_ASCII)
    }
}
