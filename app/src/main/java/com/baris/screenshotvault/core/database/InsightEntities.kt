package com.baris.screenshotvault.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.baris.screenshotvault.domain.model.TagSource

// The tables of schema 7. Everything the user decides is marked, and analysis never writes over it.

/**
 * What an image looks like in a few numbers, for finding copies. Derived from the image, so it is not in a backup.
 * [hash] is the whole picture; [crops] are the hashes of parts of it, in hex and separated by spaces, so that a cropped
 * copy is recognised too. [state] is DONE, FAILED or DEFERRED (out of reach for now).
 */
@Entity(
    tableName = "image_print",
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ImagePrintEntity(
    @PrimaryKey val screenshotId: Long,
    val version: Int,
    val state: String,
    val hash: Long? = null,
    val crops: String? = null,
    /** Four by four average colours in few bits; tells apart pictures with the same shapes. */
    val color: Long? = null,
    /** Variance of the Laplacian at a fixed size: low means blurred or empty. */
    val sharpness: Float? = null,
)

/**
 * What the text of one image says as a document. Read by rules from the recognised text; a value that is not clearly there
 * is null and never guessed. With [isEdited] the user has corrected it and no analysis writes it again.
 * Days are days since 1970-01-01, money is in minor units (cents).
 */
@Entity(
    tableName = "document",
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("type"), Index("day")],
)
data class DocumentEntity(
    @PrimaryKey val screenshotId: Long,
    val version: Int,
    /** A [com.baris.screenshotvault.core.insight.DocumentType] name. */
    val type: String,
    val confidence: Float,
    val merchant: String? = null,
    val day: Long? = null,
    /** Minutes after midnight on [day]. */
    val minute: Int? = null,
    /** Check-out, expiry or due day, depending on [type]. */
    val endDay: Long? = null,
    val totalMinor: Long? = null,
    /** ISO 4217 code. */
    val currency: String? = null,
    val taxMinor: Long? = null,
    /** Booking, invoice or order number. */
    val reference: String? = null,
    val place: String? = null,
    /** One line per item: name, tab, price in minor units or nothing. */
    val items: String? = null,
    /** A [com.baris.screenshotvault.core.insight.Spending] name. */
    val spending: String? = null,
    @ColumnInfo(defaultValue = "0") val isEdited: Boolean = false,
)

/**
 * That an image shows a kind of sensitive information, and how often. What it says is never stored here.
 */
@Entity(
    tableName = "sensitive_finding",
    primaryKeys = ["screenshotId", "kind"],
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("kind")],
)
data class SensitiveFindingEntity(
    val screenshotId: Long,
    val kind: String,
    val count: Int,
)

/**
 * An album that fills itself: [rules] is what an AlbumRules has written.
 */
@Entity(tableName = "smart_album")
data class SmartAlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val rules: String,
    val createdAt: Long,
)

/**
 * Two images that belong together; [firstId] is always the smaller id. A pair the user took apart stays as a row with
 * [isRemoved], so that analysis does not join it again.
 */
@Entity(
    tableName = "relation",
    primaryKeys = ["firstId", "secondId"],
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["firstId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["secondId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("secondId")],
)
data class RelationEntity(
    val firstId: Long,
    val secondId: Long,
    val kind: String,
    val score: Float,
    val source: TagSource,
    @ColumnInfo(defaultValue = "0") val isRemoved: Boolean = false,
)

/**
 * Something the user owns or watches. [screenshotId] is the receipt or picture it came from.
 */
@Entity(
    tableName = "product",
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("screenshotId")],
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val brand: String? = null,
    val model: String? = null,
    val screenshotId: Long? = null,
    /** Day of purchase, which is also when the warranty starts. */
    val day: Long? = null,
    val priceMinor: Long? = null,
    val currency: String? = null,
    val warrantyMonths: Int? = null,
    /** The price the user is waiting for. */
    val targetMinor: Long? = null,
    val createdAt: Long,
)

/**
 * One price of a product on one day, typed in or read from an image. Never fetched: the app has no internet access.
 */
@Entity(
    tableName = "price_entry",
    foreignKeys = [
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("productId"), Index("screenshotId")],
)
data class PriceEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val day: Long,
    val amountMinor: Long,
    val currency: String,
    val screenshotId: Long? = null,
)

/**
 * Travel documents close together in time. With [isEdited] the user has named it or set its days.
 */
@Entity(tableName = "trip")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startDay: Long,
    val endDay: Long,
    @ColumnInfo(defaultValue = "0") val isEdited: Boolean = false,
)

/**
 * An image in a trip. One the user took out stays as a row with [isRemoved].
 */
@Entity(
    tableName = "trip_item",
    primaryKeys = ["tripId", "screenshotId"],
    foreignKeys = [
        ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("screenshotId")],
)
data class TripItemEntity(
    val tripId: Long,
    val screenshotId: Long,
    val source: TagSource,
    @ColumnInfo(defaultValue = "0") val isRemoved: Boolean = false,
)

/**
 * Only ever created by the user, if need be from a suggestion. [repeatRule] is a RepeatRule name.
 */
@Entity(
    tableName = "reminder",
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("dueAt"), Index("screenshotId"), Index("productId")],
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueAt: Long,
    val repeatRule: String,
    val screenshotId: Long? = null,
    val productId: Long? = null,
    val doneAt: Long? = null,
    val createdAt: Long,
)

/**
 * A suggestion the user turned down, by its key, so that it is not made again.
 */
@Entity(tableName = "dismissal")
data class DismissalEntity(
    @PrimaryKey val key: String,
)

/**
 * One entry of the private vault. Everything about it, its kind and its source image included, is inside [payload], which
 * is encrypted; nothing here says what it is.
 */
@Entity(tableName = "vault_item")
class VaultItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val payload: ByteArray,
    val createdAt: Long,
)
