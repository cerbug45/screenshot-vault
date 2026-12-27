package com.baris.screenshotvault.data.vision

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ML Kit's base labeler with the model bundled in the APK, at its default confidence threshold. */
class MlKitVisualAnalyzer @Inject constructor() : VisualAnalyzer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var labeler: ImageLabeler? = null
    private var idle: Job? = null

    override suspend fun analyze(bitmap: Bitmap): List<VisualLabel> = withContext(Dispatchers.Default) {
        // ML Kit rejects anything smaller.
        if (bitmap.width < MIN_SIDE || bitmap.height < MIN_SIDE) return@withContext emptyList()
        ensureActive()
        labeler().process(InputImage.fromBitmap(bitmap, 0)).await()
            .map { visualLabel(it.text, it.confidence, it.index) }
            .sortedByDescending { it.confidence }
    }

    @Synchronized
    private fun labeler(): ImageLabeler {
        idle?.cancel()
        return labeler ?: ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS).also { labeler = it }
    }

    @Synchronized
    override fun release() {
        idle?.cancel()
        labeler?.close()
        labeler = null
    }

    @Synchronized
    override fun rest() {
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_MS)
            // Not once the next image has come after all.
            synchronized(this@MlKitVisualAnalyzer) { if (isActive) release() }
        }
    }

    // Not cancellable on purpose: the bitmap must stay alive until ML Kit is done with it.
    private suspend fun com.google.android.gms.tasks.Task<List<ImageLabel>>.await(): List<ImageLabel> =
        suspendCoroutine { continuation ->
            addOnSuccessListener { continuation.resume(it) }
            addOnFailureListener { continuation.resumeWithException(it) }
            addOnCanceledListener { continuation.resumeWithException(IllegalStateException("Labeling was cancelled")) }
        }

    private companion object {
        const val MIN_SIDE = 32
        const val IDLE_MS = 30_000L
    }
}
