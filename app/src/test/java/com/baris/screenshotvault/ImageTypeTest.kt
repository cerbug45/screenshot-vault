package com.baris.screenshotvault

import com.baris.screenshotvault.data.image.canDecode
import com.baris.screenshotvault.data.image.imageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageTypeTest {
    @Test
    fun contentCountsForMoreThanTheClaimedType() {
        assertEquals("image/jpeg", imageType("image/jpeg", "application/octet-stream", "image/png"))
        assertEquals("image/jpeg", imageType(null, "image/jpg", null))
        assertEquals("image/svg+xml", imageType(null, "image/svg+xml", null))
    }

    @Test
    fun formatsTooNewForTheDeviceAreRecognised() {
        assertFalse(canDecode("image/heic", 26))
        assertFalse(canDecode("image/avif", 30))
        assertTrue(canDecode("image/avif", 31))
        assertTrue(canDecode("image/jpeg", 26))
    }
}
