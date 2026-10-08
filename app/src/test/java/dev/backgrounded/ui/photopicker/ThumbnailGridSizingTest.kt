package dev.backgrounded.ui.photopicker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailGridSizingTest {
    @Test fun `default is the original density and pinching inward cannot shrink it`() {
        for (width in listOf(380f, 700f, 1200f)) {
            assertEquals(100f, ThumbnailGridSizing.clampSize(width, 40f), 0f)
            assertEquals(((width + 6) / 106).toInt(), ThumbnailGridSizing.columns(width, 100f))
        }
    }

    @Test fun `largest previews fill a phone column but retain multiple columns on wide screens`() {
        assertEquals(1, ThumbnailGridSizing.columns(380f, 10000f))
        assertEquals(2, ThumbnailGridSizing.columns(700f, 10000f))
        assertEquals(3, ThumbnailGridSizing.columns(1200f, 10000f))
        assertTrue(ThumbnailGridSizing.maximumSize(1200f) <= 480f)
    }

    @Test fun `tiny resized windows and nonfinite preferred sizes remain valid`() {
        assertEquals(1, ThumbnailGridSizing.columns(80f, 500f))
        assertEquals(80f, ThumbnailGridSizing.clampSize(80f, Float.NaN), 0f)
        assertEquals(1024, ThumbnailGridSizing.decodeSize(2500))
        assertEquals(320, ThumbnailGridSizing.decodeSize(300))
    }

    @Test fun `inner screen cells do not jump to double sized decoded previews`() {
        for (pixels in listOf(257, 280, 300, 320, 321, 350, 384, 385, 430, 512, 513, 600)) {
            val raw = ThumbnailGridSizing.decodeSize(pixels)
            val composed = ThumbnailGridSizing.composedHeight(pixels)
            assertTrue(raw >= pixels && raw <= pixels * 1.35f)
            assertTrue(composed >= pixels && composed <= pixels * 1.35f)
        }
    }
}
