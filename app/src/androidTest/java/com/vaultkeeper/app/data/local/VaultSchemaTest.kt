package com.vaultkeeper.app.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Proves the schema's own guarantees against a real SQLCipher database, opened the way the app
 * opens it.
 *
 * This replaced CredentialsMigrationTest when the four schema versions were collapsed into one
 * before the first release. That suite existed to prove three migrations moved data without losing
 * it -- but it was also the only place anywhere that proved `ON DELETE SET NULL` is genuinely in
 * force, and that assertion has nothing to do with migrating. Deleting the migrations without
 * rescuing it would have quietly removed the only evidence that deleting a group cannot destroy a
 * password.
 *
 * Why a device and not a JVM test: every claim here belongs to SQLite, not to Kotlin. A fake
 * repository can imitate `ON DELETE SET NULL` perfectly and would go on agreeing with a schema that
 * had lost the clause. Room's own schema validation is likewise a runtime check performed when the
 * database opens, so it only happens on a real open.
 *
 * Note the test method names are camelCase, not backticked sentences like the JVM suites use.
 * `minSdk 29` means DEX version 039, and spaces in a SimpleName are only legal from 040.
 */
@RunWith(AndroidJUnit4::class)
class VaultSchemaTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        // Normally done in VaultKeeperApplication.onCreate; repeated calls are a no-op.
        System.loadLibrary("sqlcipher")
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB)
    }

    /**
     * Opens the test database through the production configuration: the real SQLCipher factory and
     * no destructive fallback, so Room validates the tables it finds against the schema generated
     * from the entities and throws rather than silently rebuilding.
     */
    private fun openDatabase(): VaultDatabase =
        Room.databaseBuilder(context, VaultDatabase::class.java, TEST_DB)
            .openHelperFactory(SupportOpenHelperFactory(PASSPHRASE.toByteArray()))
            .build()

    private fun credential(name: String, groupId: Long?) = CredentialEntity(
        siteName = name,
        siteUrl = null,
        username = "someone",
        encryptedPassword = "payload-$name",
        groupId = groupId,
        createdAt = 100,
        updatedAt = 200,
    )

    /**
     * The delete policy, proved rather than assumed.
     *
     * Managing folders must never be able to destroy a password, which is the same direction as the
     * undo window on the list and as import merging rather than replacing. Stating it in the schema
     * is what makes it hold on every delete path, including ones written later by someone who never
     * read CredentialEntity -- so what is asserted here is that the clause reached the database,
     * not that some Kotlin remembered to clear the column first.
     */
    @Test
    fun deletingAGroupNullsItsCredentialsAndDeletesNone() = runBlocking {
        val database = openDatabase()
        val credentialDao = database.credentialDao()
        val groupDao = database.groupDao()

        val workId = groupDao.insert(GroupEntity(name = "Work", createdAt = 1))
        val personalId = groupDao.insert(GroupEntity(name = "Personal", createdAt = 2))
        credentialDao.insertAll(listOf(credential("GitHub", workId)))
        credentialDao.insertAll(listOf(credential("Jira", workId)))
        credentialDao.insertAll(listOf(credential("Netflix", personalId)))

        groupDao.deleteById(workId)

        val rows = credentialDao.observeAll().first()
        assertEquals("no credential may be deleted with its group", 3, rows.size)
        assertNull(rows.single { it.credential.siteName == "GitHub" }.group)
        assertNull(rows.single { it.credential.siteName == "Jira" }.group)
        assertEquals("Personal", rows.single { it.credential.siteName == "Netflix" }.group?.name)

        database.close()
    }

    /**
     * The other half of the delete policy: what is remembered about a credential goes with it.
     *
     * An orphan would do more than take up room. Ids are handed out again, so it would come to
     * belong to whichever credential got that id next, and autofill would suggest that one instead.
     */
    @Test
    fun deletingACredentialForgetsWhereItWasUsed() = runBlocking {
        val database = openDatabase()
        val credentialDao = database.credentialDao()
        val linkDao = database.autofillLinkDao()

        val link = AutofillLinkEntity(credentialId = 0, "com.bank", "certificate", webHost = "", "Bank")
        val (bank, other) = credentialDao.insertWithLinks(
            listOf(
                NewCredentialRow(credential("Bank", null), listOf(link)),
                NewCredentialRow(credential("Other", null), listOf(link.copy(webHost = "a.com"))),
            ),
        )
        // The same place twice is one memory, not an error.
        linkDao.insert(link.copy(credentialId = bank))
        assertEquals(listOf(bank), linkDao.find("com.bank", "").map { it.credentialId })
        assertEquals(1, credentialDao.getById(bank)?.links?.size)

        // An edit is not a delete, and must not be implemented as one.
        credentialDao.update(credential("Renamed", null).copy(id = bank))
        assertEquals(1, linkDao.find("com.bank", "").size)

        credentialDao.deleteById(bank)
        assertEquals(emptyList<AutofillLinkEntity>(), linkDao.find("com.bank", ""))
        assertEquals(listOf(other), linkDao.find("com.bank", "a.com").map { it.credentialId })

        database.close()
    }

    /**
     * A login saved from an app that Android was hiding, and what is filled in once it is not.
     *
     * On a device because of the last case: two rows becoming one is a primary key conflict, and
     * what SQLite does about it is in the statement and not in any Kotlin.
     */
    @Test
    fun recognisingAnAppFillsInOnlyWhatWasMissing() = runBlocking {
        val database = openDatabase()
        val credentialDao = database.credentialDao()
        val linkDao = database.autofillLinkDao()
        val hidden = AutofillLinkEntity(credentialId = 0, "com.bank", certificate = "", webHost = "", "com.bank")
        val (unnamed, named) = credentialDao.insertWithLinks(
            listOf(
                NewCredentialRow(credential("com.bank", null), listOf(hidden)),
                NewCredentialRow(credential("Savings", null), listOf(hidden, hidden.copy(certificate = "key"))),
            ),
        )

        for (id in listOf(unnamed, named)) {
            linkDao.recognise(AutofillLinkEntity(id, "com.bank", "key", webHost = "", "My Bank"))
        }

        assertEquals("My Bank", credentialDao.getById(unnamed)?.credential?.siteName)
        assertEquals("Savings", credentialDao.getById(named)?.credential?.siteName)
        for (id in listOf(unnamed, named)) {
            assertEquals(
                listOf(AutofillLinkEntity(id, "com.bank", "key", webHost = "", "My Bank")),
                credentialDao.getById(id)?.links,
            )
        }
        database.close()
    }

    /**
     * The counts on the manage-groups screen come from a LEFT JOIN, and LEFT is the load-bearing
     * word: a group with nothing in it still has to appear on the screen whose entire job is
     * managing it. An INNER JOIN would make an empty group invisible exactly where it is managed.
     */
    @Test
    fun groupCountsIncludeEmptyGroups() = runBlocking {
        val database = openDatabase()
        val groupDao = database.groupDao()

        val bankingId = groupDao.insert(GroupEntity(name = "Banking", createdAt = 1))
        groupDao.insert(GroupEntity(name = "Empty", createdAt = 2))
        database.credentialDao().insertAll(listOf(credential("Chase", bankingId)))

        val groups = groupDao.observeAllWithCounts().first()
        assertEquals(listOf("Banking", "Empty"), groups.map { it.name })
        assertEquals(listOf(1, 0), groups.map { it.credentialCount })

        database.close()
    }

    /**
     * Reopening is what runs Room's schema validation, and running it is the point of this test.
     *
     * The identity hash Room stores on creation is compared against the one generated from the
     * entities on every subsequent open. With `fallbackToDestructiveMigration` deliberately absent,
     * a drift between the two throws here instead of emptying a user's vault -- so this asserts the
     * baseline schema is self-consistent and that the no-fallback policy has not been relaxed.
     */
    @Test
    fun aDatabaseCreatedByThisBuildReopensAndKeepsItsRows() = runBlocking {
        val first = openDatabase()
        val groupId = first.groupDao().insert(GroupEntity(name = "Banking", createdAt = 1))
        first.credentialDao().insertAll(listOf(credential("Chase", groupId)))
        first.close()

        val second = openDatabase()
        val rows = second.credentialDao().observeAll().first()
        assertEquals(1, rows.size)
        assertNotNull("the relation must survive a reopen", rows.single().group)
        assertEquals("Banking", rows.single().group?.name)
        second.close()
    }

    private companion object {
        const val TEST_DB = "schema-test.db"
        const val PASSPHRASE = "schema-test-passphrase"
    }
}
