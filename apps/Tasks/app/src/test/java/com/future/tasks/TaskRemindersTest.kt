package com.future.tasks

import com.future.tasks.data.TaskReminders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TaskRemindersTest {
    private lateinit var savedZone: TimeZone

    @Before fun setZone() { savedZone = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jerusalem")) }
    @After fun restoreZone() { TimeZone.setDefault(savedZone) }

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Calendar =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, min) }

    @Test
    fun evening_offeredOnlyBefore20() {
        val morning = TaskReminders.presets(at(2026, 12, 16, 10)).map { it.first }
        val night = TaskReminders.presets(at(2026, 12, 16, 21)).map { it.first }
        assertTrue("הערב 20:00" in morning)
        assertFalse("הערב 20:00" in night)
    }

    @Test
    fun allPresetsAreInTheFuture() {
        for (h in listOf(0, 9, 19, 20, 23)) {
            val now = at(2026, 12, 16, h, 30)
            TaskReminders.presets(now).forEach { (label, time) ->
                assertTrue("$label at $h:30", time > now.timeInMillis)
            }
        }
    }

    @Test
    fun label_todayTomorrowAndDate() {
        val now = at(2026, 12, 16, 10)
        assertEquals("היום 20:00", TaskReminders.label(at(2026, 12, 16, 20).timeInMillis, now))
        assertEquals("מחר 09:00", TaskReminders.label(at(2026, 12, 17, 9).timeInMillis, now))
        assertEquals("20.12 09:00", TaskReminders.label(at(2026, 12, 20, 9).timeInMillis, now))
    }

    @Test
    fun label_tomorrowAcrossDstEnd() {
        // ישראל חוזרת לשעון חורף ב-25.10.2026: היום ההוא ארוך ב-שעה
        val now = at(2026, 10, 24, 22)
        assertEquals("מחר 09:00", TaskReminders.label(at(2026, 10, 25, 9).timeInMillis, now))
        val now2 = at(2026, 10, 25, 22)
        assertEquals("מחר 09:00", TaskReminders.label(at(2026, 10, 26, 9).timeInMillis, now2))
    }

    @Test
    fun label_tomorrowAcrossDstStart() {
        // מעבר לשעון קיץ ב-27.3.2026: היום ההוא קצר בשעה
        val now = at(2026, 3, 26, 22)
        assertEquals("מחר 09:00", TaskReminders.label(at(2026, 3, 27, 9).timeInMillis, now))
        val now2 = at(2026, 3, 27, 22)
        assertEquals("מחר 09:00", TaskReminders.label(at(2026, 3, 28, 9).timeInMillis, now2))
    }
}
