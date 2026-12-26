package com.baris.screenshotvault.core.database

import androidx.room3.ColumnTypeConverter
import com.baris.screenshotvault.domain.model.ContentFormat

class ContentFormatConverter {
    @ColumnTypeConverter
    fun toKey(format: ContentFormat): String = format.key

    /** A value this version does not know reads as UNKNOWN. */
    @ColumnTypeConverter
    fun fromKey(key: String): ContentFormat = ContentFormat.fromKey(key)
}
