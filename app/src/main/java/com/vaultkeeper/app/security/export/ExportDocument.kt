package com.vaultkeeper.app.security.export

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// LEARN: The file layout, and why it is two lines of text rather than a packed binary blob.
//
//   line 1   {"format":"vaultkeeper.export","version":1,"kdf":{...},"iv":"..."}
//   line 2   <base64 of the AES-256-GCM ciphertext>
//
// Three properties come out of that shape, and each was the reason for it:
//
// 1. The KDF parameters travel *with* the file. A reader never has to guess how the key was
//    derived, so the iteration count can be raised in a later release without orphaning every file
//    already written. A format that hardcodes its cost is a format that can never be strengthened.
// 2. The header is plaintext on purpose and leaks nothing worth having -- that this is a
//    VaultKeeper export, and how expensive it was to key. age, PEM and KeePass all do the same.
//    The salt is in there too; a salt is not a secret, it exists to defeat precomputed tables.
// 3. It is inspectable. A user can open the file and see what algorithm holds their passwords,
//    which is the difference between trusting a claim and checking it.
//
// LEARN: Line 1's raw bytes are fed to the cipher as GCM's additional authenticated data (AAD),
// which is what stops the header from being a soft spot. Most of it is already tamper-evident by
// accident -- edit the salt or the iteration count and the derived key is simply wrong, so the tag
// check fails -- but `format` and `version` feed nothing, and without AAD a file could be relabelled
// as a different format version and still decrypt. Binding the exact header bytes closes that, and
// costs one extra argument at each Cipher.init.

/** Envelope written as line 1. Every field here is public metadata; none of it is a secret. */
@Serializable
internal data class ExportEnvelope(
    val format: String = FORMAT_ID,
    val version: Int = FORMAT_VERSION,
    val kdf: KdfParameters,
    /** Base64 GCM initialisation vector. Not secret; it must merely never repeat under one key. */
    val iv: String,
) {
    companion object {
        const val FORMAT_ID: String = "vaultkeeper.export"

        /** Bump only for a breaking layout change; readers refuse versions they do not know. */
        const val FORMAT_VERSION: Int = 1
    }
}

/** How the user's passphrase becomes a 256-bit key. Recorded so a reader need not assume. */
@Serializable
internal data class KdfParameters(
    val algorithm: String,
    val iterations: Int,
    /** Base64, 16 random bytes, fresh for every export. */
    val salt: String,
    @SerialName("key_length_bits")
    val keyLengthBits: Int,
)

/**
 * The plaintext that gets encrypted: the whole vault, as line 2's payload before sealing.
 *
 * Ids are deliberately absent. A credential's id is a row number local to the database it came
 * from, meaningless on the device importing it, and carrying it over would either collide with an
 * existing row or force the importer to rewrite it anyway. Timestamps *are* carried, because
 * "created three years ago" is real information the user would notice losing.
 */
@Serializable
internal data class ExportPayload(
    val credentials: List<ExportedCredential>,
    /**
     * Every group name in the vault, including ones with nothing in them yet.
     *
     * Defaulted, so a file written before groups were records still decodes: its groups are
     * whatever its credentials name, and this list is simply empty. An empty group is still
     * something the user deliberately made, and a backup that drops it has not restored the vault.
     */
    val groups: List<String> = emptyList(),
)

@Serializable
internal data class ExportedCredential(
    @SerialName("site_name")
    val siteName: String,
    @SerialName("site_url")
    val siteUrl: String? = null,
    val username: String,
    val password: String,
    /**
     * LEARN: Optional, with a default, and that is what makes adding it a non-breaking change in
     * both directions -- which is why FORMAT_VERSION stays at 1 rather than becoming 2.
     *
     * Backwards: a file written before groups existed has no `group` key, and the default supplies
     * null, so every old export still imports. Forwards: a build that predates this field meets an
     * unknown key and ignores it, because the reader is configured with ignoreUnknownKeys = true --
     * see the Json block in AesGcmVaultExportCodec, which exists for exactly this case. Bumping the
     * version would instead make every file written from here unreadable by an older install, for
     * a field that older install can safely not know about.
     */
    val group: String? = null,
    @SerialName("created_at")
    val createdAt: Long,
    @SerialName("updated_at")
    val updatedAt: Long,
    /** Optional for the same reason as [group]. */
    val links: List<ExportedLink> = emptyList(),
    val notes: String? = null,
    /** The one-time code key as an otpauth:// link, which is how every other app writes it too. */
    val totp: String? = null,
)

/**
 * An app or website this login is remembered for.
 *
 * Unlike a group's id these mean the same on every phone: an app keeps its package name and its
 * developer's certificate wherever it is installed. So they are carried as they are.
 */
@Serializable
internal data class ExportedLink(
    @SerialName("package_name")
    val packageName: String,
    val certificate: String,
    @SerialName("web_host")
    val webHost: String,
    val label: String,
)
