package com.baris.screenshotvault.data.ocr

import android.graphics.Bitmap
import android.util.Log
import com.baris.screenshotvault.core.insight.WordBox
import com.baris.screenshotvault.data.image.ImageStore
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Reads in the app's own process, one picture after the other. */
class MlKitOcrEngine @Inject constructor(store: ImageStore, private val plan: ScriptPlan) : OcrEngine {
    private val reader = ImageReader(store)

    override fun takeWorthRereading(): List<String> = plan.takePostponed()

    override suspend fun recognize(uri: String, onRead: (String) -> Unit): String = try {
        val order = plan.order()
        val reading = reader.read(uri, order) { onRead(it.text) }
        plan.learn(uri, order, reading)
        reading.text
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // The failure is recorded per screenshot; the cause is only visible here. No recognised text is logged.
        Log.w("VaultOcr", "Recognition failed", e)
        throw e
    }

    override suspend fun words(picture: Bitmap): List<List<WordBox>> = reader.words(picture, plan.order())

    override fun release() = reader.release()

    override fun rest() = reader.rest()
}
