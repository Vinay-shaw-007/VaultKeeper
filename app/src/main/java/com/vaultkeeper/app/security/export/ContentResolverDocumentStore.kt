package com.vaultkeeper.app.security.export

import android.content.Context
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.vaultkeeper.app.domain.export.DocumentStore
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * [DocumentStore] over the Storage Access Framework.
 *
 * LEARN: Why export goes through the system picker rather than writing to a path of its own
 * choosing. The app never sees a filesystem path and never requests a storage permission: the user
 * chooses the destination, and the app receives a Uri scoped to that one document. So the file
 * lands where the user said, in a location they can find, and VaultKeeper gains no standing access
 * to anything else on the device. Writing to external storage directly would need a permission that
 * grants far more than this feature needs, and would put a file full of passwords somewhere the
 * user did not pick and may never think to delete.
 */
class ContentResolverDocumentStore(
    private val context: Context,
) : DocumentStore {

    /**
     * Mode "wt", not the default "w".
     *
     * A plain "w" opens for writing without truncating, so exporting over an existing, longer file
     * leaves the tail of the old one past the end of the new -- producing a file whose trailing
     * bytes are a previous export's ciphertext. "wt" truncates first. This matters more than usual
     * here because re-exporting over yesterday's backup is the obvious thing for a user to do.
     */
    override fun write(uri: String, bytes: ByteArray) {
        val stream = context.contentResolver.openOutputStream(uri.toUri(), "wt")
            ?: error("Could not open the selected file for writing.")
        stream.use { it.write(bytes) }
    }

    override fun read(uri: String): ByteArray {
        val stream = context.contentResolver.openInputStream(uri.toUri())
            ?: error("Could not open the selected file for reading.")
        // One byte more than is allowed is enough to know, and stops a film chosen by mistake from
        // being read into memory until the app dies.
        val bytes = stream.use { it.readUpTo(MAX_BYTES + 1) }
        check(bytes.size <= MAX_BYTES) { "This file is too large to be a list of passwords." }
        return bytes
    }

    override fun delete(uri: String): Boolean = try {
        DocumentsContract.deleteDocument(context.contentResolver, uri.toUri())
    } catch (_: Exception) {
        // Not every place a file can be in allows it, and each says so in its own way.
        false
    }

    private fun InputStream.readUpTo(limit: Int): ByteArray {
        val collected = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (collected.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - collected.size()))
            if (count < 0) break
            collected.write(buffer, 0, count)
        }
        return collected.toByteArray()
    }

    private companion object {
        /** Room for tens of thousands of logins. */
        const val MAX_BYTES = 16 * 1024 * 1024
    }
}
