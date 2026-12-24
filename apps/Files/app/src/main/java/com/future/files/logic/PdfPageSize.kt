package com.future.files.logic

import kotlin.math.sqrt

/**
 * גודל הביטמפ שעמוד PDF מצויר בו: פי 2 מהעמוד (חד על המסך), עם תקרת פיקסלים. גודל העמוד
 * מגיע מהקובץ - תוכנית בנייה או כרזה סרוקה הגיעו כך למאות מגה-בייט לעמוד אחד.
 */
object PdfPageSize {
    private const val SCALE = 2.0
    internal const val MAX_PIXELS = 4_000_000.0

    fun bitmapSize(pageWidth: Int, pageHeight: Int): Pair<Int, Int> {
        val w = pageWidth.coerceAtLeast(1)
        val h = pageHeight.coerceAtLeast(1)
        val scale = minOf(SCALE, sqrt(MAX_PIXELS / (w.toDouble() * h)))
        return (w * scale).toInt().coerceAtLeast(1) to (h * scale).toInt().coerceAtLeast(1)
    }
}
