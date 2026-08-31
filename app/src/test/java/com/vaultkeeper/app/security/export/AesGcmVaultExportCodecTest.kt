package com.vaultkeeper.app.security.export

import com.vaultkeeper.app.domain.export.ImportOutcome
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The export format's contract, pinned.
 *
 * LEARN: This suite runs on the JVM with no device, which is only possible because the codec
 * deliberately uses `javax.crypto` and `java.util.Base64` rather than anything from the Android
 * Keystore. That was a design constraint, not a happy accident: the export file is the one artefact
 * this app produces that has to remain readable by a *different* device later, so its behaviour has
 * to be nailed down by tests that run on every build rather than only when a phone is plugged in.
 *
 * The iteration count is the one thing deliberately not exercised at its production value -- 600,000
 * rounds of PBKDF2 twice per test would add minutes to `gradlew test`. Everything that could
 * actually break the format is here instead: the round trip, the failure modes, and the tamper
 * checks.
 */
class AesGcmVaultExportCodecTest {

    private val codec = AesGcmVaultExportCodec()

    /** Most tests care about credentials, not groups; this keeps the noise out of their calls. */
    private val GROUPS = emptyList<String>()

    /** Hoisted rather than built per test: the compiler flags a Json created at each use site. */
    private val json = Json { ignoreUnknownKeys = true }

    private val vault = listOf(
        credential("GitHub", "https://github.com", "alice", "correct horse battery staple"),
        credential("Bank", null, "alice@example.com", "p@ssw0rd with spaces & symbols"),
    )

    @Test
    fun `round trips a vault`() {
        val file = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())

        val outcome = codec.decrypt(file, PASSPHRASE.toCharArray())

        val recovered = (outcome as ImportOutcome.Success).credentials
        assertEquals(2, recovered.size)
        assertEquals("GitHub", recovered[0].siteName)
        assertEquals("https://github.com", recovered[0].siteUrl)
        assertEquals("alice", recovered[0].username)
        assertEquals("correct horse battery staple", recovered[0].password)
        // A null URL has to survive as null rather than as the string "null".
        assertEquals(null, recovered[1].siteUrl)
        assertEquals("p@ssw0rd with spaces & symbols", recovered[1].password)
    }

    @Test
    fun `preserves timestamps but not ids`() {
        val file = codec.encrypt(
            listOf(credential("Site", null, "u", "p").copy(id = 42L, createdAtEpochMillis = 1_000L, updatedAtEpochMillis = 2_000L)),
            GROUPS,
            PASSPHRASE.toCharArray(),
        )

        val recovered = (codec.decrypt(file, PASSPHRASE.toCharArray()) as ImportOutcome.Success)
            .credentials
            .single()

        assertEquals(1_000L, recovered.createdAtEpochMillis)
        assertEquals(2_000L, recovered.updatedAtEpochMillis)
        // The originating row number is meaningless on the importing device -- see ExportPayload.
        assertEquals(Credential.NO_ID, recovered.id)
    }

    @Test
    fun `a wrong passphrase yields nothing, not garbage`() {
        val file = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())

        val outcome = codec.decrypt(file, "a different passphrase".toCharArray())

        // GCM's tag check is what makes this a clean failure rather than plausible-looking rubbish.
        assertEquals(ImportOutcome.WrongPassphrase, outcome)
    }

    @Test
    fun `a non-ASCII passphrase round trips`() {
        // LEARN: The reason this test exists. PBEKeySpec takes a CharArray and leaves the
        // char-to-byte conversion to the provider, and providers have historically disagreed --
        // some encode UTF-8, some keep only the low byte of each char, which silently weakens the
        // passphrase and makes the derived key implementation-dependent. Inside the app that is
        // invisible; for a file meant to be reopened on another device it is a file that stops
        // opening. The codec pins the input to explicit UTF-8 bytes, and this is what proves it.
        val unicode = "pässwörd–ключ–🔐–значение"
        val file = codec.encrypt(vault, GROUPS, unicode.toCharArray())

        val outcome = codec.decrypt(file, unicode.toCharArray())

        assertTrue(outcome is ImportOutcome.Success)
        // And a passphrase that differs only past the ASCII range must still fail.
        assertEquals(
            ImportOutcome.WrongPassphrase,
            codec.decrypt(file, "pässwörd–ключ–🔐–значенио".toCharArray()),
        )
    }

    @Test
    fun `tampering with the ciphertext is detected`() {
        val file = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())
        // Flip a character deep inside the base64 payload on line 2.
        val flipped = file.copyOf()
        val payloadStart = file.indexOf('\n'.code.toByte()) + 1
        val target = payloadStart + 10
        flipped[target] = if (flipped[target] == 'A'.code.toByte()) 'B'.code.toByte() else 'A'.code.toByte()

        val outcome = codec.decrypt(flipped, PASSPHRASE.toCharArray())

        assertNotEquals(
            "A modified payload must never decrypt",
            ImportOutcome.Success(vault, GROUPS),
            outcome,
        )
    }

    @Test
    fun `tampering with the header is detected`() {
        // LEARN: This is the test the AAD binding exists for. The salt and the iteration count are
        // already tamper-evident by accident -- change either and the derived key is simply wrong.
        // `version` feeds nothing, so without the header being authenticated, a file could be
        // relabelled as a different format version and still decrypt cleanly. Passing line 1 as
        // GCM's additional authenticated data is what closes that.
        val file = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())
        val text = String(file, Charsets.UTF_8)
        val relabelled = text.replace("\"version\":1", "\"version\": 1")

        val outcome = codec.decrypt(relabelled.toByteArray(Charsets.UTF_8), PASSPHRASE.toCharArray())

        // Even a semantically identical edit -- one added space -- changes the authenticated bytes.
        assertEquals(ImportOutcome.WrongPassphrase, outcome)
    }

    @Test
    fun `a file that is not an export is reported as such`() {
        val outcome = codec.decrypt(
            "just some text\nthat is not base64 either".toByteArray(),
            PASSPHRASE.toCharArray(),
        )

        assertTrue("Expected NotAnExport but was $outcome", outcome is ImportOutcome.NotAnExport)
    }

    @Test
    fun `a file with no separator is reported as not an export`() {
        val outcome = codec.decrypt("no newline anywhere".toByteArray(), PASSPHRASE.toCharArray())

        assertTrue(outcome is ImportOutcome.NotAnExport)
    }

    @Test
    fun `a future format version is refused rather than misread`() {
        val file = String(codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray()), Charsets.UTF_8)
            .replace("\"version\":1", "\"version\":99")

        val outcome = codec.decrypt(file.toByteArray(Charsets.UTF_8), PASSPHRASE.toCharArray())

        val reason = (outcome as ImportOutcome.NotAnExport).reason
        assertTrue("Expected a version-specific message, got: $reason", reason.contains("newer"))
    }

    @Test
    fun `a file declaring a weakened cost is refused`() {
        // A file edited down to 1,000 iterations would derive a key far more cheaply than this
        // build considers safe. Refusing it stops a downgrade from passing as a valid backup.
        val file = String(codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray()), Charsets.UTF_8)
            .replace("\"iterations\":600000", "\"iterations\":1000")

        val outcome = codec.decrypt(file.toByteArray(Charsets.UTF_8), PASSPHRASE.toCharArray())

        assertTrue(outcome is ImportOutcome.NotAnExport)
    }

    @Test
    fun `the header is readable and states how the file was keyed`() {
        val file = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())

        val header = String(file, Charsets.UTF_8).substringBefore('\n')

        // Deliberately public metadata: a user can open the file and check the claim rather than
        // trust it, and a future reader can raise the cost without orphaning old files.
        assertTrue(header, header.contains("\"format\":\"vaultkeeper.export\""))
        assertTrue(header, header.contains("\"version\":1"))
        assertTrue(header, header.contains("PBKDF2WithHmacSHA256"))
        assertTrue(header, header.contains("\"iterations\":600000"))
        // What must NOT be in it.
        assertTrue("The header leaked a password", !header.contains("correct horse"))
    }

    @Test
    fun `two exports of the same vault differ`() {
        val first = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())
        val second = codec.encrypt(vault, GROUPS, PASSPHRASE.toCharArray())

        // A fresh salt and IV per export. Identical files would leak that the vault had not
        // changed between two backups, and reusing an IV under one key is catastrophic for GCM.
        assertNotEquals(String(first, Charsets.UTF_8), String(second, Charsets.UTF_8))
    }

    @Test
    fun `an empty vault round trips as empty`() {
        val file = codec.encrypt(emptyList(), emptyList(), PASSPHRASE.toCharArray())

        val outcome = codec.decrypt(file, PASSPHRASE.toCharArray())

        assertEquals(emptyList<Credential>(), (outcome as ImportOutcome.Success).credentials)
    }

    @Test
    fun `a group survives the round trip, and so does the absence of one`() {
        val file = codec.encrypt(
            listOf(
                credential("Prod API", null, "svc", "p")
                    .copy(group = CredentialGroup(id = 7, name = "Production")),
                credential("Scratch", null, "me", "p"),
            ),
            listOf("Production"),
            PASSPHRASE.toCharArray(),
        )

        val outcome = codec.decrypt(file, PASSPHRASE.toCharArray()) as ImportOutcome.Success
        val recovered = outcome.credentials

        // By name, and with no id: the codec has no database to resolve one against, so it returns
        // a named-but-unsaved group and ImportVaultUseCase turns it into a real row.
        assertEquals("Production", recovered[0].group?.name)
        assertEquals(CredentialGroup.NO_ID, recovered[0].group?.id)
        // Ungrouped must come back as null rather than "" or the string "null": the list renders
        // those as three different things, only one of which is right.
        assertEquals(null, recovered[1].group)
        // The group list travels separately so an empty group survives a backup too.
        assertEquals(listOf("Production"), outcome.groups)
    }

    @Test
    fun `a payload written before groups existed still reads`() {
        // Deliberately not a round trip -- the point is a file this build did not write. Bumping
        // FORMAT_VERSION for the new field would have made every such file unreadable, which is
        // exactly why `group` is optional with a default instead.
        val legacy = """{"credentials":[{"site_name":"GitHub","site_url":null,""" +
            """"username":"alice","password":"hunter2","created_at":100,"updated_at":200}]}"""

        val payload = json.decodeFromString<ExportPayload>(legacy)

        assertEquals(1, payload.credentials.size)
        assertEquals(null, payload.credentials.single().group)
    }

    private fun credential(name: String, url: String?, user: String, password: String) = Credential(
        siteName = name,
        siteUrl = url,
        username = user,
        password = password,
        createdAtEpochMillis = 1_700_000_000_000L,
        updatedAtEpochMillis = 1_700_000_000_000L,
    )

    private companion object {
        const val PASSPHRASE = "a genuinely long export passphrase"
    }
}
