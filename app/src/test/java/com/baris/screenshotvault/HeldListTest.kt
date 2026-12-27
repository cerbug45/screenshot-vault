package com.baris.screenshotvault

import com.baris.screenshotvault.feature.gallery.HeldList
import org.junit.Assert.assertEquals
import org.junit.Test

class HeldListTest {
    private val held = HeldList<Int>()

    @Test
    fun staysStillWhileImportingAndCatchesUpAfterwards() {
        assertEquals(listOf(1), held.update(listOf(1), true, "a", 2))
        assertEquals(listOf(2, 1), held.update(listOf(2, 1), true, "a", 2))
        assertEquals(listOf(2, 1), held.update(listOf(3, 2, 1), true, "a", 2))
        held.release()
        assertEquals(listOf(3, 2, 1), held.update(listOf(3, 2, 1), true, "a", 2))
        assertEquals(listOf(4, 3, 2, 1), held.update(listOf(4, 3, 2, 1), false, "a", 2))
    }

    @Test
    fun followsRemovalsAndANewOrder() {
        val first = listOf(3, 2, 1)
        held.update(first, true, "newest", 2)
        assertEquals(listOf(3, 1), held.update(listOf(3, 1), true, "newest", 2))
        val old = listOf(4, 3, 1)
        held.update(old, true, "oldest", 2)
        assertEquals(listOf(1, 3, 4), held.update(listOf(1, 3, 4), true, "oldest", 2))
        assertEquals(listOf(1, 3, 4), held.update(listOf(1, 3, 4, 5), true, "oldest", 2))
    }
}
