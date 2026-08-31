package com.vaultkeeper.app.domain.export

import com.vaultkeeper.app.domain.model.Credential

// LEARN: The export codec is declared here and implemented in `security`, for the same reason
// KeyProvider and VaultKeyStore are split: the use-cases that orchestrate export and import belong
// in domain, and domain must stay compilable with nothing platform-specific on the classpath.
// Declaring the contract on this side keeps the dependency arrow pointing inward -- security
// depends on domain, never the reverse -- and it means ExportVaultUseCase can be tested against a
// stub codec without doing 600,000 rounds of PBKDF2 per test.
//
// LEARN: Why this is the one place in the app where a *user-chosen* passphrase does real work.
// Everywhere else, a secret is rescued by the device: the 4-digit PIN is only defensible because a
// Keystore key binds it to this phone, the lockout caps guessing at five tries, and an attacker
// holding a copy of the file cannot begin. An export file has none of that. It leaves the device,
// so there is no key to bind to, no counter to trip, and no hardware to ask. An attacker holding it
// gets unlimited offline guesses at whatever the user typed.
//
// That single fact drives every parameter below it: the passphrase minimum is a real minimum rather
// than a nod at one, and the KDF is deliberately slow enough to be felt on the legitimate path.
interface VaultExportCodec {

    /**
     * Serialises [credentials] and seals them under [passphrase].
     *
     * The returned bytes are the complete file: a plaintext header naming the KDF parameters, then
     * the ciphertext. The header is deliberately readable -- see ExportDocument for why storing the
     * parameters beside the data is what lets the cost be raised later without orphaning old files.
     *
     * [groups] is every group name in the vault, including ones nothing is filed under yet -- an
     * empty group is still something the user made, and a backup that silently drops it is a backup
     * that does not restore the vault. Credentials carry their group by name for the same reason
     * ids are dropped: a group id is local to the device that assigned it.
     *
     * [passphrase] is a CharArray so the caller can zero it afterwards; this method does not.
     */
    fun encrypt(
        credentials: List<Credential>,
        groups: List<String>,
        passphrase: CharArray,
    ): ByteArray

    /**
     * Reverses [encrypt].
     *
     * Returns a result rather than throwing, because a wrong passphrase is the *expected* outcome
     * here, not an exceptional one -- exactly as VaultPassphraseProvider.unlockWithPin returns null
     * rather than letting AEADBadTagException escape. The distinction the caller needs is between
     * "you typed the wrong passphrase" and "this file is not a VaultKeeper export", and those are
     * different enough to deserve different types.
     */
    fun decrypt(fileBytes: ByteArray, passphrase: CharArray): ImportOutcome
}

/** The three ways reading an export file can end. Exhaustive, so the UI cannot forget a case. */
sealed interface ImportOutcome {

    data class Success(
        val credentials: List<Credential>,
        /** Every group named in the file, including empty ones. Names, never ids. */
        val groups: List<String>,
    ) : ImportOutcome

    /**
     * The file parsed, but the ciphertext did not authenticate.
     *
     * Almost always a wrong passphrase. It is indistinguishable from a corrupted or truncated
     * payload, and deliberately so: GCM's tag check answers one question -- "was this produced by
     * this key over these exact bytes" -- and inventing a confident "wrong password" message for a
     * failure that could equally be a damaged file would mislead the user.
     */
    data object WrongPassphrase : ImportOutcome

    /** Not a VaultKeeper export at all, or written by a format version this build cannot read. */
    data class NotAnExport(val reason: String) : ImportOutcome
}
