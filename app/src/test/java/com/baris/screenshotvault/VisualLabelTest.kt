package com.baris.screenshotvault

import com.baris.screenshotvault.data.vision.VisualLabel
import com.baris.screenshotvault.data.vision.visualLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class VisualLabelTest {
    @Test
    fun theModelsOwnWordsAreKeptBesideOneSpelling() {
        assertEquals(VisualLabel("fast_food", 0.75f, "Fast food", 48), visualLabel("Fast food", 0.75f, 48))
        assertEquals("receipt", visualLabel(" Receipt ", 0.5f, 240).label)
    }
}
