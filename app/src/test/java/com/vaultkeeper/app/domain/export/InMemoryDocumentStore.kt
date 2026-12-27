package com.vaultkeeper.app.domain.export

/**
 * A [DocumentStore] that is just a map, standing in for the Storage Access Framework.
 *
 * The uri is an opaque key here, which is exactly the property that made the interface take a
 * String: android.net.Uri is stubbed on the JVM and throws on use, so a store keyed by Uri could
 * only be faked on a device.
 */
class InMemoryDocumentStore : DocumentStore {

    val files: MutableMap<String, ByteArray> = mutableMapOf()

    /** Set to make the next read or write fail, standing in for a revoked or dead provider. */
    var failWith: Exception? = null

    override fun write(uri: String, bytes: ByteArray) {
        failWith?.let { throw it }
        // Copied on the way in: the export use-case zeroes its buffer after handing it over, and a
        // fake that stored the same array would silently end up holding a block of zeros.
        files[uri] = bytes.copyOf()
    }

    override fun read(uri: String): ByteArray {
        failWith?.let { throw it }
        return files[uri]?.copyOf() ?: error("No such document: $uri")
    }

    override fun delete(uri: String): Boolean = files.remove(uri) != null
}
