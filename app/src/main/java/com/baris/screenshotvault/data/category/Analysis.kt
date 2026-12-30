package com.baris.screenshotvault.data.category

import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.core.database.AnalysisResult
import com.baris.screenshotvault.core.database.ScreenshotEntity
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
 * and the result has version 0 so that the image stays queued. [labels] are those stored for the image if it has been
 * looked at already.
 */
suspend fun analyse(
    store: ImageStore, row: ScreenshotEntity, judge: TextJudge = TextJudge.Plain, imageOptional: Boolean = false, labels: String? = null,
): AnalysisResult {
    val found = judge.judge(row.displayName, row.extractedText, StoredLabels.inside(labels))
    var version = CategoryClassifier.VERSION
    var format = row.contentFormat
    if (format == ContentFormat.UNKNOWN) format = FormatDetector.detect(row.displayName, row.mimeType, hasCameraExif = false)
    if (format == ContentFormat.UNKNOWN || format == ContentFormat.GRAPHIC) {
        try {
            format = FormatDetector.detect(row.displayName, row.mimeType, store.hasCameraExif(row.uri), width = row.width, height = row.height)
        } catch (e: ImageStoreException) {
            if (!imageOptional) throw e
            format = ContentFormat.UNKNOWN
            version = 0
        }
    }
    return AnalysisResult(
        categoryId = found.category.categoryId,
        subcategoryId = found.category.subcategoryId,
        confidence = found.category.confidence,
        format = format,
        tags = found.tags.map { TagOnImage(it.key, null, it.kind, TagSource.AUTO, it.confidence, false) },
        version = version,
        isLearned = found.isLearned,
    )
}
