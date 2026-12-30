package com.baris.screenshotvault

import com.baris.screenshotvault.feature.home.TimeLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeLeftTest {
    private var now = 0L
    private val left = TimeLeft { now }

    @Test
    fun followsTheSpeedOfTheLastMinute() {
        assertNull(left.after(0, 100))
        now += 2_000
        assertNull("Too early to tell", left.after(5, 95))
        // One a second.
        repeat(10) { now += 1_000; left.after(6 + it, 94 - it) }
        now += 1_000
        assertEquals(84.0 * 13 / 16, left.after(16, 84)!! / 1_000.0, 0.2)
        // Then ten times slower. After a minute, only that counts.
        var last: Long? = null
        repeat(8) { now += 10_000; last = left.after(17 + it, 83 - it) }
        assertEquals(76 * 10_000.0, last!!.toDouble(), 5_000.0)
    }

    @Test
    fun startsOverAfterABreakAndIfImagesAreRemoved() {
        repeat(10) { left.after(it, 100 - it); now += 1_000 }
        now += 120_000
        assertNull(left.after(11, 89))
        repeat(10) { now += 1_000; left.after(12 + it, 88 - it) }
        assertNull(left.after(3, 40))
    }

    @Test
    fun nothingIsLeftWhenNothingWaits() {
        repeat(10) { left.after(it, 10 - it); now += 1_000 }
        assertNull(left.after(10, 0))
    }
}
