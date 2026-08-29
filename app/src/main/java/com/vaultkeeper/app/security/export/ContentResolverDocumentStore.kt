package com.vaultkeeper.app.security.export

import android.content.Context
import androidx.core.net.toUri
import com.vaultkeeper.app.domain.export.DocumentStore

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
        return stream.use { it.readBytes() }
    }
}
