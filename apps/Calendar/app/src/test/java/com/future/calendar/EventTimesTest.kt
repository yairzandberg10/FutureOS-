package com.future.calendar

import com.future.calendar.data.CalendarEvent
import com.future.calendar.data.EventTimes
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class EventTimesTest {
    private val il = ZoneId.of("Asia/Jerusalem")
    private val day = LocalDate.of(2026, 12, 20)

    private fun event(start: LocalDateTime, end: LocalDateTime, allDay: Boolean = false) = CalendarEvent(
        id = 1, calendarId = 1, title = "", description = "", location = "",
        startMillis = start.atZone(if (allDay) ZoneOffset.UTC else il).toInstant().toEpochMilli(),
        endMillis = end.atZone(if (allDay) ZoneOffset.UTC else il).toInstant().toEpochMilli(),
        allDay = allDay, color = 0,
    )

    private fun resave(e: CalendarEvent, start: LocalTime, end: LocalTime) =
        EventTimes.range(day, start, end, e.allDay, EventTimes.extraDays(e, il), il)

    @Test
    fun savingAMultiDayAllDayEventKeepsItsLength() {
        val e = event(day.atStartOfDay(), day.plusDays(7).atStartOfDay(), allDay = true)
        assertEquals(6L, EventTimes.extraDays(e, il))
        assertEquals(e.startMillis to e.endMillis, resave(e, LocalTime.of(9, 0), LocalTime.of(10, 0)))
    }

    @Test
    fun savingAMultiDayTimedEventKeepsItsLength() {
        val conference = event(day.atTime(9, 0), day.plusDays(2).atTime(17, 0))
        assertEquals(conference.startMillis to conference.endMillis, resave(conference, LocalTime.of(9, 0), LocalTime.of(17, 0)))
        val trip = event(day.atTime(20, 0), day.plusDays(2).atTime(10, 0))
        assertEquals(trip.startMillis to trip.endMillis, resave(trip, LocalTime.of(20, 0), LocalTime.of(10, 0)))
    }

    @Test
    fun overnightEventMovedToTheMorningIsNotADayLonger() {
        val night = event(day.atTime(22, 0), day.plusDays(1).atTime(2, 0))
        assertEquals(0L, EventTimes.extraDays(night, il))
        assertEquals(night.startMillis to night.endMillis, resave(night, LocalTime.of(22, 0), LocalTime.of(2, 0)))
        val (s, e) = resave(night, LocalTime.of(10, 0), LocalTime.of(11, 0))
        assertEquals(3_600_000L, e - s)
    }

    @Test
    fun newEventsAreUnchanged() {
        val (s, e) = EventTimes.range(day, LocalTime.of(9, 0), LocalTime.of(10, 0), false, 0L, il)
        assertEquals(3_600_000L, e - s)
        val (as_, ae) = EventTimes.range(day, LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, true, 0L, il)
        assertEquals(86_400_000L, ae - as_)
    }
}
