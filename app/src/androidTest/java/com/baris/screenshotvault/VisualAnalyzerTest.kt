package com.baris.screenshotvault

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.vision.MlKitVisualAnalyzer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Shows that the bundled model loads and runs, offline in CI. The image is drawn, so which labels come out says
 * nothing about accuracy and is not checked.
 */
@RunWith(AndroidJUnit4::class)
class VisualAnalyzerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theBundledModelRunsOnAnUprightTile() = runBlocking {
        val analyzer = MlKitVisualAnalyzer()
        val uri = textImage(context, "visual.jpg", listOf("Visual prototype"), rotate = 90)
        var tiles = 0
        try {
            AndroidImageStore(context).forEachTile(uri) { tile ->
                val labels = analyzer.analyze(tile.bitmap)
                assertTrue(labels.all { it.rawLabel.isNotBlank() && it.confidence in 0f..1f })
                assertFalse(tile.bitmap.isRecycled)
                tiles++
            }
        } finally {
            analyzer.release()
        }
        assertEquals(1, tiles)
    }

    @Test
    fun theAppHasNoInternetPermission() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(Manifest.permission.INTERNET in info.requestedPermissions.orEmpty())
    }
}
