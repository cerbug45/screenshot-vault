package com.baris.screenshotvault.data.image

import com.baris.screenshotvault.core.vision.Pixels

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

/** [stagedUri] is a private copy, or null if access to the original will last. */
data class Prepared(val stagedUri: String?, val displayName: String?)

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

    /** Secures access to a queued file beyond this process: a lasting grant, or else a private copy. */
    suspend fun prepare(uri: String): Prepared

    suspend fun deleteStaged(uri: String)

    /** True if the private copy made by [prepare] is still there. */
    suspend fun hasStaged(uri: String): Boolean

    /** Removes private copies no queued item refers to. */
    suspend fun removeStaged(knownUris: Set<String>)

    /** True if the stored image will still open after a restart. */
    suspend fun isDurable(uri: String, storageType: String): Boolean

    /** Releases the grant, or deletes the app-owned copy. */
    suspend fun discard(uri: String, storageType: String)

    suspend fun removeOrphans(knownUris: Set<String>)

    /**
     * Decodes the image upright and no larger than text recognition needs. Very tall images arrive as overlapping
     * tiles, top to bottom. Each bitmap is only valid inside [action]. Throws [ImageStoreException].
     */
    suspend fun forEachTile(uri: String, detail: Detail = Detail.TEXT, action: suspend (ImageTile) -> Unit)

    /**
     * True if the file says a camera took it. False when it does not, or when access is lost for good (the grant or
     * the app's copy is gone). Throws [ImageStoreException] when the file cannot be read now but may be later.
     */
    suspend fun hasCameraExif(uri: String): Boolean = false

    /** Hands the file itself to [action]. Throws [ImageStoreException]. */
    suspend fun read(uri: String, action: (java.io.InputStream) -> Unit) {
        throw ImageStoreException(com.baris.screenshotvault.domain.model.ImportError.INACCESSIBLE)
    }

    /**
     * The whole image upright and with about [pixels] pixels at most, as a bitmap that can be drawn on. It belongs to the
     * caller. Throws like [forEachTile].
     */
    suspend fun picture(uri: String, pixels: Long): android.graphics.Bitmap {
        throw ImageStoreException(com.baris.screenshotvault.domain.model.ImportError.INACCESSIBLE)
    }

    /** The image upright and small, for comparing it with others. Null if it is damaged. Throws like [forEachTile]. */
    suspend fun preview(uri: String): Pixels? = null

    /** True if the user has let this app write to the folder the original is in, so that [deleteOriginal] can work. */
    suspend fun canDeleteOriginal(uri: String): Boolean = false

    /** Deletes the file on the device for good. Only ever called after the user has confirmed exactly this. */
    suspend fun deleteOriginal(uri: String): Boolean = false
}

/** How much of an image is needed. Decoding less of it is faster and takes less memory. */
enum class Detail(internal val pixels: Long) {
    /** About 24 MB as a bitmap, and more than any phone screen. */
    TEXT(6_000_000),

    /** To see what is in the picture; the model itself looks at far fewer pixels. */
    SUBJECT(1_000_000),
}

/** [keepFrom] until [keepUntil] is the part of [bitmap], in its own pixels, that no other tile is responsible for. */
class ImageTile(
    val bitmap: android.graphics.Bitmap,
    val keepFrom: Int,
    val keepUntil: Int,
    val isLast: Boolean = true,
)
