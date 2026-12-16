package com.future.clock.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Calendar
import java.util.TimeZone

class ClockFormatTest {

    // --- שעון עצר ---

    @Test
    fun `stopwatch zero`() = assertEquals("00:00.00", ClockFormat.stopwatch(0))

    @Test
    fun `stopwatch drops sub-centisecond millis and rolls seconds into minutes`() {
        assertEquals("00:01.23", ClockFormat.stopwatch(1_239))
        assertEquals("01:00.00", ClockFormat.stopwatch(60_000))
        assertEquals("01:59.99", ClockFormat.stopwatch(119_999))
    }

    @Test
    fun `stopwatch past 99 minutes keeps counting minutes`() =
        assertEquals("100:00.00", ClockFormat.stopwatch(100 * 60_000L))

    // --- טיימר ---

    @Test
    fun `timer register shifts digits in from the right`() {
        var v = 0
        for (d in listOf(1, 3, 0)) v = ClockFormat.typeTimerDigit(v, d)
        assertEquals(130, v)
        assertEquals("01:30", ClockFormat.mmssText(v))
    }

    @Test
    fun `seven minutes can be typed as 7 0 0`() {
        // רגרסיה: קודם ה-0 השני נדחה (00:70) ואי אפשר היה להגיע ל-07:00.
        var v = 0
        for (d in listOf(7, 0, 0)) v = ClockFormat.typeTimerDigit(v, d)
        assertEquals("07:00", ClockFormat.mmssText(v))
        assertEquals(7 * 60_000L, ClockFormat.timerMillis(v))
    }

    @Test
    fun `sixteen thirty can be typed`() {
        var v = 0
        for (d in listOf(1, 6, 3, 0)) v = ClockFormat.typeTimerDigit(v, d)
        assertEquals("16:30", ClockFormat.mmssText(v))
    }

    @Test
    fun `fifth digit pushes the oldest one out`() {
        var v = 0
        for (d in listOf(1, 2, 3, 4, 5)) v = ClockFormat.typeTimerDigit(v, d)
        assertEquals(2345, v)
    }

    @Test
    fun `seconds above 59 count as overflow minutes`() {
        assertEquals(90_000L, ClockFormat.timerMillis(90)) // 00:90
        assertEquals((99 * 60 + 99) * 1000L, ClockFormat.timerMillis(9999))
        assertEquals(0L, ClockFormat.timerMillis(0))
    }

    @Test
    fun `remaining time rounds up so the last second shows 00 01`() {
        assertEquals("00:01", ClockFormat.timerRemaining(1))
        assertEquals("00:01", ClockFormat.timerRemaining(1_000))
        assertEquals("00:02", ClockFormat.timerRemaining(1_001))
        assertEquals("00:00", ClockFormat.timerRemaining(0))
        assertEquals("00:00", ClockFormat.timerRemaining(-500))
        assertEquals("01:30", ClockFormat.timerRemaining(90_000))
    }

    @Test
    fun `passed seconds is never negative`() {
        assertEquals(0L, ClockFormat.timerPassedSeconds(10_000, 10_000))
        assertEquals(4L, ClockFormat.timerPassedSeconds(10_000, 5_500))
        assertEquals(0L, ClockFormat.timerPassedSeconds(10_000, 12_000))
    }

    @Test
    fun `widget shows hours only from one hour`() {
        assertEquals("59:59", ClockFormat.widgetTimeLeft(3_599_999))
        assertEquals("1:00:00", ClockFormat.widgetTimeLeft(3_600_000))
        assertEquals("00:00", ClockFormat.widgetTimeLeft(-1))
    }

    // --- שעון עולם ---

    private val jerusalem = ZoneId.of("Asia/Jerusalem")

    private fun millis(zdt: ZonedDateTime) = zdt.toInstant().toEpochMilli()

    @Test
    fun `new york in winter is minus 7 hours and same day at noon`() {
        val now = millis(ZonedDateTime.of(2026, 1, 15, 12, 0, 0, 0, jerusalem))
        val ny = ZoneId.of("America/New_York")
        assertEquals(-420, ClockFormat.offsetDiffMinutes(ny, now, jerusalem))
        assertEquals("−7", ClockFormat.offsetHoursText(-420))
        assertEquals(0, ClockFormat.dayDelta(ny, now, jerusalem))
    }

    @Test
    fun `tokyo late evening is already tomorrow`() {
        val now = millis(ZonedDateTime.of(2026, 1, 15, 22, 0, 0, 0, jerusalem))
        assertEquals(1, ClockFormat.dayDelta(ZoneId.of("Asia/Tokyo"), now, jerusalem))
    }

    @Test
    fun `los angeles early morning is still yesterday`() {
        val now = millis(ZonedDateTime.of(2026, 1, 15, 3, 0, 0, 0, jerusalem))
        assertEquals(-1, ClockFormat.dayDelta(ZoneId.of("America/Los_Angeles"), now, jerusalem))
    }

    @Test
    fun `india has half hour offset and zero diff gives null`() {
        val now = millis(ZonedDateTime.of(2026, 1, 15, 12, 0, 0, 0, jerusalem))
        val diff = ClockFormat.offsetDiffMinutes(ZoneId.of("Asia/Kolkata"), now, jerusalem)
        assertEquals(210, diff)
        assertEquals("+3:30", ClockFormat.offsetHoursText(diff))
        assertNull(ClockFormat.offsetHoursText(0))
    }

    @Test
    fun `time wheel wraps at both ends`() {
        assertEquals(0, ClockFormat.wrapInRange(24, 0..23))
        assertEquals(23, ClockFormat.wrapInRange(-1, 0..23))
        assertEquals(59, ClockFormat.wrapInRange(-1, 0..59))
        assertEquals(30, ClockFormat.wrapInRange(30, 0..59))
    }
}

/** מעורר: מעבר חצות, סוף שנה ושעון קיץ (בשעון ירושלים, בלי תלות באזור הזמן של מכונת ה-CI). */
class AlarmEdgeCasesTest {
    private val tz = TimeZone.getTimeZone("Asia/Jerusalem")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int, s: Int = 0) = Calendar.getInstance(tz).apply {
        clear()
        set(y, m, d, h, min, s)
    }

    private fun trigger(alarm: Alarm, now: Calendar) =
        Calendar.getInstance(tz).apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

    @Test
    fun `midnight alarm just before midnight fires in seconds`() {
        val now = at(2026, Calendar.SEPTEMBER, 4, 23, 59, 30)
        val t = trigger(Alarm(1, 0, 0, emptySet()), now)
        assertEquals(30_000L, t.timeInMillis - now.timeInMillis)
        assertEquals(5, t.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `alarm at exactly now goes to tomorrow, not now`() {
        val now = at(2026, Calendar.SEPTEMBER, 4, 7, 0)
        val t = trigger(Alarm(1, 7, 0, emptySet()), now)
        assertEquals(5, t.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `recurring alarm wraps over new year`() {
        // 31.12.2026 הוא יום חמישי; המעורר רק בימי ראשון -> 3.1.2027.
        val now = at(2026, Calendar.DECEMBER, 31, 9, 0)
        val t = trigger(Alarm(1, 6, 30, setOf(Calendar.SUNDAY)), now)
        assertEquals(2027, t.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, t.get(Calendar.MONTH))
        assertEquals(3, t.get(Calendar.DAY_OF_MONTH))
        assertEquals(Calendar.SUNDAY, t.get(Calendar.DAY_OF_WEEK))
    }

    @Test
    fun `alarm keeps its wall clock hour across the spring dst switch`() {
        // בישראל השעון זז קדימה ב-27.3.2026 (שישי) בשתיים בלילה.
        val now = at(2026, Calendar.MARCH, 26, 8, 0)
        val t = trigger(Alarm(1, 7, 0, setOf(Calendar.FRIDAY)), now)
        assertEquals(27, t.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, t.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, t.get(Calendar.MINUTE))
        assertEquals(22 * 3_600_000L, t.timeInMillis - now.timeInMillis) // 23 שעות קיר פחות השעה שדולגה
    }

    @Test
    fun `alarm keeps its wall clock hour across the autumn dst switch`() {
        // השעון חוזר אחורה ב-25.10.2026 (ראשון).
        val now = at(2026, Calendar.OCTOBER, 24, 8, 0)
        val t = trigger(Alarm(1, 7, 0, emptySet()), now)
        assertEquals(25, t.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, t.get(Calendar.HOUR_OF_DAY))
        assertEquals(24 * 3_600_000L, t.timeInMillis - now.timeInMillis)
    }

    @Test
    fun `every day alarm fires next day when today's time passed`() {
        val now = at(2026, Calendar.SEPTEMBER, 4, 10, 0)
        val all = (Calendar.SUNDAY..Calendar.SATURDAY).toSet()
        val t = trigger(Alarm(1, 9, 0, all), now)
        assertEquals(5, t.get(Calendar.DAY_OF_MONTH))
    }
}
