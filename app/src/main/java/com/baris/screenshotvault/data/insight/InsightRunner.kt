package com.baris.screenshotvault.data.insight

import android.util.Log
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.TextReading
import com.baris.screenshotvault.core.insight.SensitiveScanner
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.UnreadText
import com.baris.screenshotvault.core.insight.DocumentFacts
import com.baris.screenshotvault.core.insight.DocumentReader
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

/**
 * Reads every recognised text as a document. It only watches the database, so it covers new images, a newer version of
 * the rules and work cut short by a shutdown. Texts are cheap to read, so this runs whenever the app does.
 */
@Singleton
class InsightRunner @Inject constructor(private val dao: InsightDao) {
    /** Runs until cancelled. */
    suspend fun run(dispatcher: CoroutineDispatcher = Dispatchers.Default): Unit = withContext(dispatcher) {
        dao.observeUnreadCount(DocumentReader.VERSION).distinctUntilChanged().conflate().collect { waiting ->
            if (waiting > 0) readAll()
            // Images are read one by one. Their texts are cheaper to go through a few at a time.
            delay(PAUSE_MS)
        }
    }

    suspend fun readAll() {
        while (true) {
            val batch = dao.unreadTexts(DocumentReader.VERSION, BATCH)
            if (batch.isEmpty()) return
            // Written together: a transaction for each would be most of the work.
            dao.saveReadings(batch.map { read(it) })
        }
    }

    private fun read(row: UnreadText): TextReading {
        val category = CatalogCategory.fromId(row.categoryId)
        val subcategory = Subcategory.fromId(row.subcategoryId)
        return try {
            val facts = DocumentReader.read(row.extractedText, category, subcategory, LocalDate.now())
            // Only the kinds are kept. What was found stays in the text, which the user can have removed.
            val findings = SensitiveScanner.scan(row.extractedText, facts.type, isChat = subcategory == Subcategory.SOCIAL_CHAT)
            TextReading(facts.toEntity(row.id), findings.groupingBy { it.kind.name }.eachCount())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // One odd text must not stop the others. Only the kind of error is logged, never the text.
            Log.w("VaultInsight", "Reading failed: ${e.javaClass.simpleName}")
            TextReading(DocumentFacts().toEntity(row.id), emptyMap())
        }
    }

    private companion object {
        const val BATCH = 100
        const val PAUSE_MS = 1_000L
    }
}

internal fun DocumentFacts.toEntity(id: Long) = DocumentEntity(
    screenshotId = id, version = DocumentReader.VERSION, type = type.name, confidence = confidence, merchant = merchant,
    day = day?.toEpochDay(), minute = minute, endDay = endDay?.toEpochDay(), totalMinor = totalMinor, currency = currency,
    taxMinor = taxMinor, reference = reference, place = place, items = DocumentReader.writeItems(items), spending = spending?.name,
)
