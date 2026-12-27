package com.baris.screenshotvault.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource

/** A built-in tag has a [key] and no [customName]; a tag made by the user has a [customName] and no [key]. */
@Entity(tableName = "tag", indices = [Index(value = ["key"], unique = true)])
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String?,
    val customName: String?,
    val kind: TagKind,
)

/**
 * One tag on one image; the pair is the primary key.
 *
 * A removed tag stays as a row with [isRemoved], so that analysis does not add it again. Automatic analysis must only
 * insert with IGNORE and must never update or delete a row that is [TagSource.USER] or removed. REPLACE is not safe
 * here or on [TagEntity]: it would overwrite the user's choice or cascade to the links.
 */
@Entity(
    tableName = "screenshot_tag",
    primaryKeys = ["screenshotId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = ScreenshotEntity::class, parentColumns = ["id"], childColumns = ["screenshotId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class ScreenshotTagEntity(
    val screenshotId: Long,
    val tagId: Long,
    val source: TagSource,
    /** Null for a tag the user added. */
    val confidence: Float?,
    @ColumnInfo(defaultValue = "0") val isRemoved: Boolean = false,
)
