package com.future.clock.logic

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * בדיקות ל-nextTriggerMillis - התיקון המרכזי לבאג שבו alarm.days הוגדר
 * ב-data class אבל מעולם לא נקרא בפועל בזמן התזמון (כל אזעקה, כולל
 * "חוזרת", תוזמנה בפועל כחד-פעמית ליום הקרוב הבא). ר' AlarmLogic.kt
 * ו-CHANGELOG.md לפירוט המלא של הבאג המקורי.
 */
class AlarmLogicTest {

    /** יום שישי, 10:00 - נקודת ייחוס קבועה לכל הבדיקות כדי שלא יהיו תלויות בתאריך הריצה בפועל. */
    private fun friday10am(): Calendar = Calendar.getInstance().apply {
        set(2026, Calendar.SEPTEMBER, 4, 10, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun Calendar.dayOfWeek() = get(Calendar.DAY_OF_WEEK)
    private fun Calendar.hour() = get(Calendar.HOUR_OF_DAY)
    private fun Calendar.minute() = get(Calendar.MINUTE)

    @Test
    fun `one-time alarm later today schedules for today`() {
        val now = friday10am()
        val alarm = Alarm(id = 1, hour = 18, minute = 0, days = emptySet())
        val trigger = Calendar.getInstance().apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

        assertEquals(now.get(Calendar.DAY_OF_YEAR), trigger.get(Calendar.DAY_OF_YEAR))
        assertEquals(18, trigger.hour())
        assertEquals(0, trigger.minute())
    }

    @Test
    fun `one-time alarm earlier today schedules for tomorrow`() {
        val now = friday10am()
        val alarm = Alarm(id = 1, hour = 7, minute = 50, days = emptySet())
        val trigger = Calendar.getInstance().apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

        assertEquals(now.get(Calendar.DAY_OF_YEAR) + 1, trigger.get(Calendar.DAY_OF_YEAR))
        assertEquals(7, trigger.hour())
        assertEquals(50, trigger.minute())
    }

    @Test
    fun `recurring alarm picks nearer of two days later this week`() {
        // מהיום (שישי) - חמישי הבא רחוק (6 ימים), שבת קרובה (יום אחד) - צריך לבחור בשבת.
        val now = friday10am()
        val thursday = Calendar.THURSDAY
        val saturday = Calendar.SATURDAY
        val alarm = Alarm(id = 2, hour = 7, minute = 0, days = setOf(thursday, saturday))
        val trigger = Calendar.getInstance().apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

        assertEquals(saturday, trigger.dayOfWeek())
        assertEquals(now.get(Calendar.DAY_OF_YEAR) + 1, trigger.get(Calendar.DAY_OF_YEAR))
    }

    @Test
    fun `recurring alarm on today's weekday, later today, fires today`() {
        val now = friday10am()
        val alarm = Alarm(id = 3, hour = 20, minute = 0, days = setOf(now.dayOfWeek()))
        val trigger = Calendar.getInstance().apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

        assertEquals(now.get(Calendar.DAY_OF_YEAR), trigger.get(Calendar.DAY_OF_YEAR))
    }

    @Test
    fun `recurring alarm on today's weekday, already passed, wraps to next week`() {
        val now = friday10am()
        val alarm = Alarm(id = 4, hour = 6, minute = 0, days = setOf(now.dayOfWeek()))
        val trigger = Calendar.getInstance().apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

        assertEquals(now.get(Calendar.DAY_OF_YEAR) + 7, trigger.get(Calendar.DAY_OF_YEAR))
        assertEquals(now.dayOfWeek(), trigger.dayOfWeek())
    }

    @Test
    fun `trigger time always has zero seconds and milliseconds`() {
        // רגרסיה: SECOND אופס אבל לא MILLISECOND בקוד המקורי.
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.SEPTEMBER, 4, 10, 30, 45)
            set(Calendar.MILLISECOND, 999)
        }
        val alarm = Alarm(id = 5, hour = 18, minute = 0, days = emptySet())
        val trigger = Calendar.getInstance().apply { timeInMillis = AlarmLogic.nextTriggerMillis(alarm, now) }

        assertEquals(0, trigger.get(Calendar.SECOND))
        assertEquals(0, trigger.get(Calendar.MILLISECOND))
    }

    @Test
    fun `one-time alarm missed while the phone was off does not move to the next day`() {
        val now = friday10am().timeInMillis
        val minute = 60_000L
        // מעורר מגרסה קודמת (בלי מועד שמור), או שעוד לא הגיע
        assertEquals(AlarmLogic.MissedState.PENDING, AlarmLogic.missedState(0L, now))
        assertEquals(AlarmLogic.MissedState.PENDING, AlarmLogic.missedState(now + minute, now))
        assertEquals(AlarmLogic.MissedState.RING_NOW, AlarmLogic.missedState(now - 5 * minute, now))
        assertEquals(AlarmLogic.MissedState.EXPIRED, AlarmLogic.missedState(now - 3 * 60 * minute, now))
    }
}

class UniqueIdsTest {
    @Test
    fun `alarms with distinct ids are returned unchanged`() {
        val list = listOf(Alarm(1, 7, 0, emptySet()), Alarm(2, 8, 0, emptySet()))
        assertEquals(list, withUniqueIds(list))
    }

    @Test
    fun `a repeated id gets a new id above the maximum and keeps its time`() {
        val list = listOf(Alarm(1, 7, 0, emptySet()), Alarm(1, 8, 30, emptySet()), Alarm(3, 9, 0, emptySet()))
        val fixed = withUniqueIds(list)
        assertEquals(listOf(1, 4, 3), fixed.map { it.id })
        assertEquals(8, fixed[1].hour)
        assertEquals(30, fixed[1].minute)
    }

    @Test
    fun `changing the time or days of an alarm that is off turns it on`() {
        val off = Alarm(1, 7, 0, emptySet(), isEnabled = false)
        assertEquals(true, off.copy(hour = 8).editedFrom(off).isEnabled)
        assertEquals(true, off.copy(minute = 5).editedFrom(off).isEnabled)
        assertEquals(true, off.copy(days = setOf(2)).editedFrom(off).isEnabled)
    }

    @Test
    fun `changing only the label keeps an alarm that is off, off`() {
        val off = Alarm(1, 7, 0, emptySet(), isEnabled = false)
        assertEquals(false, off.copy(label = "x").editedFrom(off).isEnabled)
    }
}
