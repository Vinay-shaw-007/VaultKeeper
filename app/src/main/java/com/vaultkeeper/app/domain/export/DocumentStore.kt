package com.vaultkeeper.app.domain.export

// LEARN: The same seam VaultKeyStore draws for SharedPreferences, drawn here for the Storage Access
// Framework, and declared in domain for the same reason VaultExportCodec is: the export and import
// use-cases own the whole operation -- read the vault, seal it, write the file -- and a use-case
// cannot reference ContentResolver without dragging Android into the layer that is supposed to be
// free of it. Behind this interface the orchestration runs under `gradlew test` against an
// in-memory fake, and the Android implementation stays a class with nothing in it worth testing.
//
// The address is a String rather than an android.net.Uri for the same reason: Uri is an Android
// class, stubbed and throwing on a JVM. The Android implementation parses it back; a fake uses it
// as a map key.
interface DocumentStore {

    /** Overwrites the document at [uri] with [bytes]. */
    fun write(uri: String, bytes: ByteArray)

    /** Reads the document at [uri] whole. Fails on one far too large to be anything of ours. */
    fun read(uri: String): ByteArray

    /** Deletes the document at [uri]. False if whoever keeps it does not allow that. */
    fun delete(uri: String): Boolean
}
