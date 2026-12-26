package com.baris.screenshotvault.data.category

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.core.database.AnalysisResult
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.TagSource

/**
 * Everything analysis says about one image whose text has been read. The image is not read for text again, and is
 * only opened if its name does not already tell the format.
 *
 * If it cannot be opened for now, this throws [ImageStoreException]. With [imageOptional] the text is still analysed,
 * and the result has version 0 so that the image stays queued.
 */
suspend fun analyse(
    store: ImageStore,
    uri: String,
    displayName: String,
    mimeType: String,
    text: String,
    imageOptional: Boolean = false,
): AnalysisResult {
    val found = CategoryClassifier.classify(text)
    var version = CategoryClassifier.VERSION
    var format = FormatDetector.detect(displayName, mimeType, hasCameraExif = false)
    if (format != ContentFormat.SCREENSHOT && format != ContentFormat.SCAN) {
        try {
            format = FormatDetector.detect(displayName, mimeType, store.hasCameraExif(uri))
        } catch (e: ImageStoreException) {
            if (!imageOptional) throw e
            format = ContentFormat.UNKNOWN
            version = 0
        }
    }
    return AnalysisResult(
        categoryId = found.category?.id,
        subcategoryId = found.subcategory?.id,
        confidence = found.confidence,
        format = format,
        tags = found.tags.map { TagOnImage(it.key, null, it.kind, TagSource.AUTO, it.confidence, false) },
        version = version,
    )
}
