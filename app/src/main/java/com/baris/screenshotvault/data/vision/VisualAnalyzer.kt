package com.baris.screenshotvault.data.vision

import android.graphics.Bitmap
import java.util.Locale

/**
 * One thing a model sees in an image. [rawLabel] and [modelIndex] are what the model said; [label] is [rawLabel] in
 * one spelling ("Fast food" becomes "fast_food"). Neither is a category of this app, and neither is stored yet.
 */
data class VisualLabel(val label: String, val confidence: Float, val rawLabel: String, val modelIndex: Int)

fun visualLabel(rawLabel: String, confidence: Float, modelIndex: Int) = VisualLabel(
    label = rawLabel.lowercase(Locale.ROOT).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.joinToString("_"),
    confidence = confidence,
    rawLabel = rawLabel,
    modelIndex = modelIndex,
)

/** Says what is visible in an image, on the device. */
interface VisualAnalyzer {
    /**
     * Most confident first; empty if nothing is recognised. [bitmap] must already be upright, as the tiles of
     * ImageStore.forEachTile are. It is neither copied nor recycled here and must stay alive until this returns.
     * May run for several images at once.
     */
    suspend fun analyze(bitmap: Bitmap): List<VisualLabel>

    /** Frees the model. Not to be called while [analyze] runs. */
    fun release()

    /** More images are expected shortly: the model stays for a while and is freed if none come. */
    fun rest() = release()
}
