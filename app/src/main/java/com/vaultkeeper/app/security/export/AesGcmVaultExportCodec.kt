package com.vaultkeeper.app.security.export

import com.vaultkeeper.app.domain.autofill.AutofillLink
import com.vaultkeeper.app.domain.export.ImportOutcome
import com.vaultkeeper.app.domain.export.VaultExportCodec
import com.vaultkeeper.app.domain.model.Credential
import com.vaultkeeper.app.domain.model.CredentialGroup
import com.vaultkeeper.app.domain.totp.TotpKey
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// LEARN: This class exists because every other protection in the app stops at the edge of the
// device, and an export file steps over that edge.
//
// Inside the app, secrets are cheap to protect: the SQLCipher passphrase is wrapped by a
// non-exportable Keystore key, the PIN is rescued by that same device binding plus a persisted
// five-strike lockout, and an attacker with a copy of the database has nothing to attack because
// the key never left the phone. None of that survives being written to a file the user can email
// to themselves. There is no counter to trip, no hardware to consult, and no reason an attacker
// must run their guesses on this handset. The only thing standing between the file and the
// passwords is the passphrase the user chose and how expensive it is to test a guess.
//
// So the two knobs here are set for that world, not for the in-app one:
//
// - 600,000 PBKDF2 iterations, the OWASP recommendation for PBKDF2-HMAC-SHA256 and the same order
//   as Bitwarden's and 1Password's shipping defaults. It is six times the 100,000 used for the PIN,
//   and the difference is not inconsistency: the PIN's low cost is affordable *because* device
//   binding already makes offline guessing impossible, and here it is not.
// - A real passphrase minimum, enforced at the UI. PBKDF2 multiplies the cost of each guess; it
//   cannot manufacture entropy that was never typed. Against a 4-digit PIN, 600,000 iterations buys
//   perhaps a few hours of GPU time for the whole keyspace. That is why the export deliberately
//   does not reuse the app PIN.
//
// PBKDF2 rather than Argon2id is a considered trade, not an oversight. Argon2id is memory-hard and
// would blunt a GPU further, but the maintained Android binding (argon2kt) has been quiet since
// early 2025 and pulls androidx.appcompat into an app that deliberately runs on FragmentActivity
// with a plain Material theme, while Bouncy Castle's pure-Java implementation would add a ~9 MB jar
// to release builds that do not run R8. The KDF parameters are recorded in the file header, so
// adding an Argon2id variant later is a new `algorithm` value, not a breaking change.
class AesGcmVaultExportCodec : VaultExportCodec {

    private val json = Json {
        // Required: `format` and `version` both have defaults, and kotlinx.serialization omits
        // defaulted properties unless told otherwise -- which would write a header missing the two
        // fields a reader checks first, and which the AAD binding exists to protect.
        encodeDefaults = true
        // A file written by a later build may carry fields this one does not know. Ignoring them
        // lets a forward-compatible addition stay readable; a breaking change bumps `version`.
        ignoreUnknownKeys = true
    }

    override fun encrypt(
        credentials: List<Credential>,
        groups: List<String>,
        passphrase: CharArray,
    ): ByteArray {
        val salt = ByteArray(SALT_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_SIZE_BYTES).also { SecureRandom().nextBytes(it) }

        val envelope = ExportEnvelope(
            kdf = KdfParameters(
                algorithm = PBKDF2_ALGORITHM,
                iterations = PBKDF2_ITERATIONS,
                salt = salt.toBase64(),
                keyLengthBits = KEY_SIZE_BITS,
            ),
            iv = iv.toBase64(),
        )
        // Serialised once and reused verbatim as both the header line and the AAD, so the bytes
        // that get authenticated are exactly the bytes that get written. Re-serialising for the
        // second use would risk a different key order producing a header that fails its own check.
        val headerBytes = json.encodeToString(envelope).toByteArray(Charsets.UTF_8)

        val plaintext = json.encodeToString(
            ExportPayload(credentials.map { it.toExported() }, groups),
        ).toByteArray(Charsets.UTF_8)

        val key = deriveKey(passphrase, salt, PBKDF2_ITERATIONS)
        val ciphertext = try {
            Cipher.getInstance(AES_TRANSFORMATION).run {
                init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, iv))
                updateAAD(headerBytes)
                doFinal(plaintext)
            }
        } finally {
            key.zeroize()
            // The serialised vault is every password in the clear. It is unreachable the moment
            // this method returns, but zeroing shortens the window in which a heap dump would
            // contain it -- the same best-effort reasoning as VaultSession.lock().
            plaintext.fill(0)
        }

        return headerBytes + LINE_SEPARATOR + ciphertext.toBase64().toByteArray(Charsets.UTF_8)
    }

    override fun decrypt(fileBytes: ByteArray, passphrase: CharArray): ImportOutcome {
        val separator = fileBytes.indexOf(LINE_SEPARATOR)
        if (separator < 0) return ImportOutcome.NotAnExport("The file is not a VaultKeeper export.")

        val headerBytes = fileBytes.copyOfRange(0, separator)
        val envelope = try {
            json.decodeFromString<ExportEnvelope>(String(headerBytes, Charsets.UTF_8))
        } catch (_: Exception) {
            // decodeFromString throws SerializationException for malformed JSON and
            // IllegalArgumentException for a structurally valid document with the wrong shape.
            // Both mean the same thing to a caller: this is not a file we can read.
            return ImportOutcome.NotAnExport("The file is not a VaultKeeper export.")
        }

        if (envelope.format != ExportEnvelope.FORMAT_ID) {
            return ImportOutcome.NotAnExport("The file is not a VaultKeeper export.")
        }
        if (envelope.version != ExportEnvelope.FORMAT_VERSION) {
            return ImportOutcome.NotAnExport(
                "This export was written by a newer version of VaultKeeper.",
            )
        }
        if (envelope.kdf.algorithm != PBKDF2_ALGORITHM) {
            return ImportOutcome.NotAnExport("Unsupported key derivation: ${envelope.kdf.algorithm}.")
        }
        // A hostile file could otherwise ask for two billion iterations and hang the import.
        // Clamping the *upper* bound is a denial-of-service guard; the lower bound refuses a file
        // whose cost was weakened below what this build considers safe.
        if (envelope.kdf.iterations !in MIN_ACCEPTED_ITERATIONS..MAX_ACCEPTED_ITERATIONS) {
            return ImportOutcome.NotAnExport("The file declares an unsafe key derivation cost.")
        }

        val salt: ByteArray
        val iv: ByteArray
        val ciphertext: ByteArray
        try {
            salt = envelope.kdf.salt.fromBase64()
            iv = envelope.iv.fromBase64()
            ciphertext = String(
                fileBytes, separator + 1, fileBytes.size - separator - 1, Charsets.UTF_8,
            ).trim().fromBase64()
        } catch (_: IllegalArgumentException) {
            return ImportOutcome.NotAnExport("The file is damaged.")
        }

        val key = deriveKey(passphrase, salt, envelope.kdf.iterations)
        val plaintext = try {
            Cipher.getInstance(AES_TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, iv))
                // The same header bytes read off the file. A single edited byte anywhere in line 1
                // changes the AAD and fails the tag check, so the metadata is as tamper-evident as
                // the payload.
                updateAAD(headerBytes)
                doFinal(ciphertext)
            }
        } catch (_: GeneralSecurityException) {
            // AEADBadTagException, and every other way the tag can fail. Reported as a wrong
            // passphrase because that is overwhelmingly what it is, and because GCM genuinely
            // cannot tell the caller which of the two it was.
            return ImportOutcome.WrongPassphrase
        } catch (_: IllegalArgumentException) {
            return ImportOutcome.NotAnExport("The file is damaged.")
        } finally {
            key.zeroize()
        }

        return try {
            val payload = json.decodeFromString<ExportPayload>(String(plaintext, Charsets.UTF_8))
            ImportOutcome.Success(payload.credentials.map { it.toDomain() }, payload.groups)
        } catch (_: Exception) {
            // The tag passed, so this really was our ciphertext -- the plaintext inside is simply
            // not a payload this build understands.
            ImportOutcome.NotAnExport("The export contents could not be read.")
        } finally {
            plaintext.fill(0)
        }
    }

    /**
     * PBKDF2 over the passphrase's **UTF-8 bytes**, not over its chars directly.
     *
     * [PBEKeySpec] takes a CharArray and leaves the char-to-byte conversion to the provider, and
     * providers have historically disagreed about it -- some encode UTF-8, some keep only the low
     * byte of each char, which silently collapses every non-ASCII passphrase into a weaker one and
     * makes the derived key depend on which implementation ran. For a value stored inside the app
     * that ambiguity is invisible; for a file meant to be re-read on another device, possibly on a
     * different Android version, it is a file that stops opening.
     *
     * Encoding to UTF-8 here and widening each byte into a char pins the input to those exact
     * bytes, so the derivation depends on the passphrase and nothing else. ASCII passphrases are
     * unaffected either way; this is what makes a passphrase with an accent or an emoji in it
     * behave.
     */
    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val utf8 = Charsets.UTF_8.encode(java.nio.CharBuffer.wrap(passphrase))
        val bytes = ByteArray(utf8.remaining()).also { utf8.get(it) }
        val widened = CharArray(bytes.size) { (bytes[it].toInt() and 0xFF).toChar() }

        val spec = PBEKeySpec(widened, salt, iterations, KEY_SIZE_BITS)
        try {
            val derived = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
            return SecretKeySpec(derived, "AES")
        } finally {
            spec.clearPassword()
            widened.fill(' ')
            bytes.fill(0)
        }
    }

    /**
     * Wipes a derived key's bytes.
     *
     * [SecretKeySpec.getEncoded] hands back a defensive copy, so the array it returns is not the
     * one the key holds -- zeroing it clears the copy this method just made and nothing else. That
     * is still worth doing (it is one fewer live reference to key material) but it is not the
     * same as destroying the key, and pretending otherwise would be the more dangerous mistake.
     */
    private fun SecretKeySpec.zeroize() {
        encoded?.fill(0)
    }

    private fun ByteArray.indexOf(byte: Byte): Int = indexOfFirst { it == byte }

    private fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)

    private fun String.fromBase64(): ByteArray = Base64.getDecoder().decode(this)

    private fun Credential.toExported() = ExportedCredential(
        siteName = siteName,
        siteUrl = siteUrl,
        username = username,
        password = password,
        group = group?.name,
        createdAt = createdAtEpochMillis,
        updatedAt = updatedAtEpochMillis,
        links = links.map { ExportedLink(it.packageName, it.certificate, it.webHost, it.label) },
        notes = notes.ifBlank { null },
        totp = totp?.toUri(),
    )

    // Id is left at NO_ID so the importing device assigns its own. See ExportPayload for why the
    // originating row number is not carried across.
    //
    // The group comes back as a *named but unsaved* CredentialGroup, id NO_ID, because this codec
    // has no database to look a name up in. ImportVaultUseCase resolves each one against the
    // importing vault -- reusing a group of that name or creating it -- before anything is written.
    // If one ever escaped unresolved, the mapper drops an id of NO_ID and the credential lands
    // ungrouped rather than violating the foreign key.
    private fun ExportedCredential.toDomain() = Credential(
        siteName = siteName,
        siteUrl = siteUrl,
        username = username,
        password = password,
        group = group?.let { CredentialGroup(name = it) },
        createdAtEpochMillis = createdAt,
        updatedAtEpochMillis = updatedAt,
        links = links.map { AutofillLink(it.packageName, it.certificate, it.webHost, it.label) },
        notes = notes.orEmpty(),
        totp = totp?.let(TotpKey::parse),
    )

    companion object {
        /** Newline between header and payload, as a byte so the split needs no decoding first. */
        private const val LINE_SEPARATOR: Byte = '\n'.code.toByte()

        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"

        /** OWASP's recommendation for PBKDF2-HMAC-SHA256. Recorded in every file it writes. */
        const val PBKDF2_ITERATIONS: Int = 600_000

        /** Refuse a file that asks for less work than the app's own in-vault PIN derivation. */
        private const val MIN_ACCEPTED_ITERATIONS = 100_000

        /** Refuse a file crafted to hang the import on an absurd cost. */
        private const val MAX_ACCEPTED_ITERATIONS = 10_000_000

        private const val KEY_SIZE_BITS = 256
        private const val SALT_SIZE_BYTES = 16

        /** 96 bits, the size GCM is specified for; other lengths force an extra hashing step. */
        private const val IV_SIZE_BYTES = 12
        private const val TAG_SIZE_BITS = 128

        private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
