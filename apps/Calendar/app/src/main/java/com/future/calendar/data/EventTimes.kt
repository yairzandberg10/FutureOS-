package com.future.calendar.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** חישוב ההתחלה והסיום שנשמרים מתוך מה שנבחר בעורך (שעות, "כל היום"). */
object EventTimes {
    /**
     * כמה ימים שלמים האירוע נמשך מעבר ליום הראשון. שעת סיום שקטנה משעת ההתחלה היא
     * גלישה רגילה אחרי חצות (22:00-02:00) ולא יום נוסף.
     */
    fun extraDays(event: CalendarEvent, zone: ZoneId): Long {
        if (event.allDay) return (event.days.size - 1).toLong().coerceAtLeast(0)
        val start = java.time.Instant.ofEpochMilli(event.startMillis).atZone(zone)
        val end = java.time.Instant.ofEpochMilli(event.endMillis).atZone(zone)
        val span = ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate())
        val wraps = !end.toLocalTime().isAfter(start.toLocalTime())
        return (if (wraps) span - 1 else span).coerceAtLeast(0)
    }

    /**
     * (התחלה, סיום) במילישניות. [extraDays] שומר על אורך של אירוע רב-יומי בעריכה: העורך מציג
     * רק שעות, ובלי זה כל שמירה (גם של כותרת) קיצרה חופשה של שבוע ליום אחד.
     */
    fun range(
        date: LocalDate, start: LocalTime, end: LocalTime, allDay: Boolean, extraDays: Long, zone: ZoneId,
    ): Pair<Long, Long> {
        if (allDay) {
            // אירוע כל-היום נשמר בחצות UTC, והסוף בלעדי
            return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() to
                date.plusDays(1 + extraDays).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val startLocal = date.atTime(start)
        var endLocal = date.atTime(end)
        if (!endLocal.isAfter(startLocal)) endLocal = endLocal.plusDays(1)
        return startLocal.atZone(zone).toInstant().toEpochMilli() to
            endLocal.plusDays(extraDays).atZone(zone).toInstant().toEpochMilli()
    }
}
