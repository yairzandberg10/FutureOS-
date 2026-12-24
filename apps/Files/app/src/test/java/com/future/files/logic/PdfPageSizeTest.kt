package com.future.files.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageSizeTest {
    @Test
    fun ordinaryPageIsDrawnAtDoubleSize() {
        assertEquals(1190 to 1684, PdfPageSize.bitmapSize(595, 842))
    }

    @Test
    fun hugePageStaysWithinTheLimitAndKeepsItsShape() {
        val (w, h) = PdfPageSize.bitmapSize(8000, 4000)
        assertTrue(w.toLong() * h <= PdfPageSize.MAX_PIXELS.toLong())
        assertEquals(2.0, w.toDouble() / h, 0.01)
    }

    @Test
    fun brokenPageSizeStillGivesABitmap() {
        assertEquals(2 to 2, PdfPageSize.bitmapSize(0, 0))
        val (w, h) = PdfPageSize.bitmapSize(100_000, 1)
        assertTrue(w >= 1 && h >= 1)
    }
}
