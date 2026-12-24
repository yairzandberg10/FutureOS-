package com.future.settings.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class SettingsMathTest {

    // --- עוצמה: כל לחיצת 5% חייבת להזיז דרגה ---

    private fun stepUp(level: Int, max: Int) = SettingsMath.volumeLevelFor(level.toFloat() / max + 0.05f, max, level)
    private fun stepDown(level: Int, max: Int) = SettingsMath.volumeLevelFor(level.toFloat() / max - 0.05f, max, level)

    @Test
    fun `every 5 percent step up moves at least one level on a 7 level stream`() {
        for (level in 0 until 7) assertEquals("from $level", level + 1, stepUp(level, 7))
    }

    @Test
    fun `every 5 percent step down moves at least one level on a 15 level stream`() {
        for (level in 1..15) assertEquals("from $level", level - 1, stepDown(level, 15))
    }

    @Test
    fun `volume stays within bounds at the ends`() {
        assertEquals(15, SettingsMath.volumeLevelFor(1f, 15, 15))
        assertEquals(0, SettingsMath.volumeLevelFor(0f, 15, 0))
        assertEquals(15, SettingsMath.volumeLevelFor(1.2f, 15, 10))
        assertEquals(0, SettingsMath.volumeLevelFor(-0.2f, 15, 3))
    }

    @Test
    fun `seven fifteenths rounds instead of truncating`() {
        // 7f / 15 * 15 = 6.9999 - עם toInt היה 6
        assertEquals(7, SettingsMath.volumeLevelFor(7f / 15, 15, 3))
    }

    @Test
    fun `unchanged fraction keeps the current level`() =
        assertEquals(5, SettingsMath.volumeLevelFor(5f / 10, 10, 5))

    // --- בהירות ---

    @Test
    fun `brightness maps 0 to 1 onto 0 to 255`() {
        assertEquals(0, SettingsMath.brightnessLevel(0f))
        assertEquals(255, SettingsMath.brightnessLevel(1f))
        assertEquals(127, SettingsMath.brightnessLevel(0.5f))
        assertEquals(255, SettingsMath.brightnessLevel(1.5f))
        assertEquals(0, SettingsMath.brightnessLevel(-0.1f))
    }

    @Test
    fun `brightness round trip from system level`() {
        for (level in listOf(0, 1, 64, 128, 200, 255)) {
            val f = SettingsMath.brightnessFraction(level)
            // לא מאבדים יותר מדרגה אחת בדרך הלוך-חזור
            assertEquals("level $level", level.toDouble(), SettingsMath.brightnessLevel(f).toDouble(), 1.0)
        }
        assertEquals(1f, SettingsMath.brightnessFraction(255), 0f)
    }

    // --- סוללה ---

    @Test
    fun `battery percent from level and scale`() {
        assertEquals(50, SettingsMath.batteryPercent(50, 100))
        assertEquals(100, SettingsMath.batteryPercent(255, 255))
        assertEquals(33, SettingsMath.batteryPercent(1, 3))
        assertEquals(100, SettingsMath.batteryPercent(-1, 100))
        assertEquals(100, SettingsMath.batteryPercent(40, 0))
    }

    // --- כיבוי מסך ---

    @Test
    fun `screen timeout cycles through presets and wraps`() {
        assertEquals(30000, SettingsMath.nextScreenTimeout(15000))
        assertEquals(600000, SettingsMath.nextScreenTimeout(300000))
        assertEquals(15000, SettingsMath.nextScreenTimeout(600000))
    }

    @Test
    fun `unknown screen timeout behaves like 30 seconds`() =
        assertEquals(60000, SettingsMath.nextScreenTimeout(45000))

    @Test
    fun `screen timeout label parts`() {
        assertEquals(SettingsMath.TimeoutUnit.SECONDS to 15, SettingsMath.screenTimeoutParts(15000))
        assertEquals(SettingsMath.TimeoutUnit.ONE_MINUTE to 1, SettingsMath.screenTimeoutParts(60000))
        assertEquals(SettingsMath.TimeoutUnit.ONE_MINUTE to 1, SettingsMath.screenTimeoutParts(90000))
        assertEquals(SettingsMath.TimeoutUnit.MINUTES to 2, SettingsMath.screenTimeoutParts(120000))
        assertEquals(SettingsMath.TimeoutUnit.MINUTES to 10, SettingsMath.screenTimeoutParts(600000))
        assertEquals(SettingsMath.TimeoutUnit.HOURS to 1, SettingsMath.screenTimeoutParts(3600000))
    }

    // --- עדכון אבטחה ---

    @Test
    fun `security patch formats as month dot year`() {
        assertEquals("3.2026", SettingsMath.formatPatch("2026-03-05"))
        assertEquals("10.2025", SettingsMath.formatPatch("2025-10-01"))
        assertEquals("weird", SettingsMath.formatPatch("weird"))
    }

    @Test
    fun `missing or blank security patch is unknown`() {
        // קודם מחרוזת ריקה הוצגה כשורה ריקה
        assertEquals("לא ידוע", SettingsMath.formatPatch(null))
        assertEquals("לא ידוע", SettingsMath.formatPatch(""))
        assertEquals("לא ידוע", SettingsMath.formatPatch("  "))
    }

    @Test
    fun `sleep window crosses midnight`() {
        for (h in listOf(23, 0, 3, 6)) assertEquals("$h", true, SettingsMath.isSleepHour(h))
        for (h in listOf(7, 12, 22)) assertEquals("$h", false, SettingsMath.isSleepHour(h))
    }

    @Test
    fun `patch age in days`() {
        val patch = "2026-01-01"
        val start = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)!!.time
        assertEquals(0L, SettingsMath.patchAgeDays(patch, start))
        assertEquals(30L, SettingsMath.patchAgeDays(patch, start + 30L * 24 * 60 * 60 * 1000 + 5000))
        assertNull(SettingsMath.patchAgeDays(null, start))
        assertNull(SettingsMath.patchAgeDays("not a date", start))
    }
}
