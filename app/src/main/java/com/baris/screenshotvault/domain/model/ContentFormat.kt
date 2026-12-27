package com.baris.screenshotvault.domain.model

/** How an image was made, independent of what it is about. [key] is permanent. */
enum class ContentFormat(val key: String) {
    SCREENSHOT("SCREENSHOT"),
    CAMERA_PHOTO("CAMERA_PHOTO"),
    SCAN("SCAN"),
    GRAPHIC("GRAPHIC"),
    UNKNOWN("UNKNOWN"),
    ;

    companion object {
        /** A missing or unrecognised value is [UNKNOWN]. */
        fun fromKey(key: String?): ContentFormat = entries.firstOrNull { it.key == key } ?: UNKNOWN
    }
}
