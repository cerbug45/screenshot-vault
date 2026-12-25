package com.baris.screenshotvault.data.image

data class ImageInfo(
    val displayName: String,
    val mimeType: String,
    val fileSize: Long,
    val width: Int,
    val height: Int,
    val dateModified: Long,
    val contentHash: String,
)

data class StoredImage(val uri: String, val storageType: String)

class ImageStoreException(
    val error: com.baris.screenshotvault.domain.model.ImportError,
    val displayName: String? = null,
    cause: Throwable? = null,
) : Exception(error.name, cause)

/** Everything that touches the platform's files, behind strings so it can be faked in JVM tests. */
interface ImageStore {
    /** Validates the image and reads its metadata without decoding pixels. Throws [ImageStoreException]. */
    suspend fun inspect(uri: String): ImageInfo

    /** Keeps lasting access to [uri], or copies it into app storage if the system will not grant that. */
    suspend fun keep(uri: String, info: ImageInfo): StoredImage

    /** True if the stored image will still open after a restart. */
    suspend fun isDurable(uri: String, storageType: String): Boolean

    /** Releases the grant, or deletes the app-owned copy. */
    suspend fun discard(uri: String, storageType: String)

    suspend fun removeOrphans(knownUris: Set<String>)
}
