package com.baris.screenshotvault

import com.baris.screenshotvault.core.database.ScreenshotEntity

/** A screenshot as an import writes it, for tests that do not need the image itself. */
internal fun imageRow(name: String, size: Long = 1, added: Long = 1_700_000_000_000 + size, modified: Long = 0, width: Int = 1080, height: Int = 2400) =
    ScreenshotEntity(
        uri = "content://test/$name", sourceId = null, displayName = name, mimeType = "image/png", fileSize = size,
        width = width, height = height, dateAdded = added, dateModified = modified, indexedAt = null, extractedText = "",
        categoryId = null, categoryIsManual = false, isFavorite = false, ocrStatus = "PENDING", ocrError = null, contentHash = null,
    )
