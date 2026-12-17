package com.future.futureui.statusbar.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarToneTest {

    private fun solid(color: Int, w: Int, h: Int) = IntArray(w * h) { color }

    @Test
    fun `white strip is light with white dominant`() {
        val s = BarTone.measure(solid(0xFFFFFFFF.toInt(), 64, 8), 64, 8)
        assertEquals(1f, s.luma, 0.001f)
        assertEquals(0xFFFFFFFF.toInt(), s.dominant)
    }

    @Test
    fun `black strip is dark with black dominant`() {
        val s = BarTone.measure(solid(0xFF000000.toInt(), 64, 8), 64, 8)
        assertEquals(0f, s.luma, 0.001f)
        assertEquals(0xFF000000.toInt(), s.dominant)
    }

    @Test
    fun `half and half has no dominant color`() {
        val w = 64
        val h = 8
        // עמודות לסירוגין לפי קבוצות של 8: הדגימה (כל פיקסל שמיני) נופלת חצי על לבן וחצי על שחור
        val px = IntArray(w * h) { i -> if (((i % w) / 8) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        val s = BarTone.measure(px, w, h)
        assertNull(s.dominant)
        assertEquals(0.5f, s.luma, 0.01f)
    }

    @Test
    fun `small text on a colored bar keeps the bar color`() {
        val w = 80
        val h = 8
        val blue = 0xFF1060C0.toInt()
        val px = IntArray(w * h) { i -> if (i % w == 16) 0xFFFFFFFF.toInt() else blue }
        val s = BarTone.measure(px, w, h)
        assertEquals(blue, s.dominant)
    }

    @Test
    fun `empty input is safe`() {
        val s = BarTone.measure(IntArray(0), 0, 0)
        assertEquals(0f, s.luma, 0f)
        assertNull(s.dominant)
        // פחות פיקסלים ממה שהגובה מבטיח - לא קורס
        val t = BarTone.measure(IntArray(10) { 0xFFFFFFFF.toInt() }, 10, 5)
        assertEquals(1f, t.luma, 0.001f)
    }

    @Test
    fun `key driven sample waits for the debounce`() {
        assertEquals(350L, BarTone.keyDrivenDelay(now = 10_000, lastShotAt = 0, debounceMs = 350, minGapMs = 1500))
        assertEquals(350L, BarTone.keyDrivenDelay(now = 10_000, lastShotAt = 5_000, debounceMs = 350, minGapMs = 1500))
    }

    @Test
    fun `key driven sample is deferred not dropped inside the gap`() {
        assertEquals(1200L, BarTone.keyDrivenDelay(now = 10_300, lastShotAt = 10_000, debounceMs = 350, minGapMs = 1500))
        assertEquals(350L, BarTone.keyDrivenDelay(now = 11_400, lastShotAt = 10_000, debounceMs = 350, minGapMs = 1500))
    }

    @Test
    fun `a key never postpones an earlier pending sample`() {
        // דגימה של מעבר חלון ממתינה ל-1040; מקש מבקש 1350 - לא מחליפים
        assertFalse(BarTone.shouldReplace(now = 1000, pendingAt = 1040, target = 1350))
        // אין דגימה ממתינה, או שהיא כבר עברה - מתזמנים
        assertTrue(BarTone.shouldReplace(now = 1000, pendingAt = 0, target = 1350))
        assertTrue(BarTone.shouldReplace(now = 1000, pendingAt = 900, target = 1350))
        // מקש מבקש מוקדם יותר מהממתינה - מקדימים
        assertTrue(BarTone.shouldReplace(now = 1000, pendingAt = 2000, target = 1350))
    }

    @Test
    fun `relative luma matches the weights`() {
        assertEquals(1f, BarTone.relativeLuma(0xFFFFFFFF.toInt()), 0.001f)
        assertEquals(0.7152f, BarTone.relativeLuma(0xFF00FF00.toInt()), 0.001f)
    }
}
