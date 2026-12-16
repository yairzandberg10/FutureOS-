package com.future.futureui.statusbar.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class StatusBarFormatTest {

    @Test
    fun `battery percent from level and scale`() {
        assertEquals(87, StatusBarFormat.batteryPercent(87, 100))
        assertEquals(100, StatusBarFormat.batteryPercent(255, 255))
        assertEquals(49, StatusBarFormat.batteryPercent(125, 255))
    }

    @Test
    fun `missing battery extras keep the previous value`() {
        assertNull(StatusBarFormat.batteryPercent(-1, 100))
        assertNull(StatusBarFormat.batteryPercent(50, 0))
        assertNull(StatusBarFormat.batteryPercent(50, -1))
    }

    @Test
    fun `battery tone - charging wins over low`() {
        assertEquals(StatusBarFormat.BatteryTone.CHARGING, StatusBarFormat.batteryTone(5, charging = true))
        assertEquals(StatusBarFormat.BatteryTone.LOW, StatusBarFormat.batteryTone(15, charging = false))
        assertEquals(StatusBarFormat.BatteryTone.NORMAL, StatusBarFormat.batteryTone(16, charging = false))
    }

    @Test
    fun `battery fill stays inside the body`() {
        assertEquals(0f, StatusBarFormat.batteryFillWidth(20f, 0), 0f)
        assertEquals(10f, StatusBarFormat.batteryFillWidth(20f, 50), 0.001f)
        assertEquals(20f, StatusBarFormat.batteryFillWidth(20f, 140), 0f)
        assertEquals(0f, StatusBarFormat.batteryFillWidth(20f, -5), 0f)
        // אייקון צר מה-inset: רוחב שלילי לא קורס
        assertEquals(0f, StatusBarFormat.batteryFillWidth(-3f, 80), 0f)
    }

    @Test
    fun `wifi level scales to four bars`() {
        assertEquals(4, StatusBarFormat.wifiBars(4, 4))
        assertEquals(2, StatusBarFormat.wifiBars(2, 4))
        assertEquals(4, StatusBarFormat.wifiBars(5, 5))
        assertEquals(3, StatusBarFormat.wifiBars(4, 5))
        assertEquals(0, StatusBarFormat.wifiBars(0, 5))
    }

    @Test
    fun `wifi with unknown max does not divide by zero`() {
        assertEquals(4, StatusBarFormat.wifiBars(3, 0))
        assertEquals(0, StatusBarFormat.wifiBars(-1, 4))
    }

    private fun format(pattern: String, hour: Int, minute: Int): String {
        val tz = TimeZone.getTimeZone("UTC")
        val cal = Calendar.getInstance(tz).apply { clear(); set(2026, Calendar.JANUARY, 1, hour, minute) }
        return SimpleDateFormat(pattern, Locale.US).apply { timeZone = tz }.format(cal.time)
    }

    @Test
    fun `clock pattern 24 and 12 hours`() {
        assertEquals("13:05", format(StatusBarFormat.clockPattern(true), 13, 5))
        assertEquals("1:05", format(StatusBarFormat.clockPattern(false), 13, 5))
        assertEquals("12:30", format(StatusBarFormat.clockPattern(false), 0, 30))
        assertEquals("00:30", format(StatusBarFormat.clockPattern(true), 0, 30))
    }

    @Test
    fun `call duration minutes and seconds`() {
        assertEquals("0:00", StatusBarFormat.callDuration(0))
        assertEquals("0:09", StatusBarFormat.callDuration(9))
        assertEquals("1:05", StatusBarFormat.callDuration(65))
        assertEquals("61:01", StatusBarFormat.callDuration(3661))
        assertEquals("0:00", StatusBarFormat.callDuration(-3))
    }
}
