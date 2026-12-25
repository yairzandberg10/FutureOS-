package com.future.setup.importers

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import com.future.transfer.protocol.Tally
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Events go into the phone's own calendar, the one the Calendar app writes to. */
class CalendarImporter(private val context: Context) {
    private val known = HashSet<String>()
    private val calendar: Long? by lazy { localCalendar() }

    init {
        context.contentResolver.query(Events.CONTENT_URI, arrayOf(Events.TITLE, Events.DTSTART), "${Events.DELETED} = 0", null, null)?.use { c ->
            while (c.moveToNext()) known += c.getString(0).orEmpty() + "|" + c.getLong(1)
        }
    }

    fun add(items: JSONArray): Tally {
        var tally = Tally()
        val target = calendar ?: return Tally(failed = items.length())
        for (i in 0 until items.length()) {
            val e = items.getJSONObject(i)
            val title = e.optString("title")
            val start = e.optLong("start")
            if (!known.add("$title|$start")) { tally += Tally(existing = 1); continue }
            val rrule = e.optString("rrule")
            val allDay = e.optBoolean("allDay")
            val end = if (e.isNull("end")) null else e.optLong("end").takeIf { it >= start }
            val values = ContentValues().apply {
                put(Events.CALENDAR_ID, target)
                put(Events.TITLE, title)
                put(Events.DESCRIPTION, e.optString("desc"))
                put(Events.EVENT_LOCATION, e.optString("loc"))
                put(Events.DTSTART, start)
                put(Events.ALL_DAY, if (allDay) 1 else 0)
                put(Events.EVENT_TIMEZONE, if (allDay) "UTC" else e.optString("tz").ifEmpty { TimeZone.getDefault().id })
                if (rrule.isNotEmpty()) {
                    // A repeating event has a length and not an end.
                    put(Events.RRULE, rrule)
                    put(Events.DURATION, e.optString("dur").ifEmpty { "PT${((end ?: (start + HOUR)) - start) / 1000}S" })
                    exdate(e.optString("exdate"), e.optJSONArray("skip"))?.let { put(Events.EXDATE, it) }
                } else {
                    put(Events.DTEND, end ?: (start + if (allDay) 24 * HOUR else HOUR))
                }
                put(Events.HAS_ALARM, if ((e.optJSONArray("alerts")?.length() ?: 0) > 0) 1 else 0)
            }
            val uri = runCatching { context.contentResolver.insert(Events.CONTENT_URI, values) }.getOrNull()
            if (uri == null) { tally += Tally(failed = 1); continue }
            val id = ContentUris.parseId(uri)
            val alerts = e.optJSONArray("alerts") ?: JSONArray()
            for (a in 0 until minOf(alerts.length(), 5)) runCatching {
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, id)
                    put(CalendarContract.Reminders.MINUTES, alerts.getInt(a))
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                })
            }
            tally += Tally(added = 1)
        }
        return tally
    }

    /** The days a repeating event skips: cancelled ones, and changed ones that arrive as events of their own. */
    private fun exdate(own: String, skip: JSONArray?): String? {
        val f = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val more = skip?.let { a -> (0 until a.length()).map { f.format(Date(a.getLong(it))) } }.orEmpty()
        return (listOf(own) + more).filter { it.isNotEmpty() }.joinToString(",").takeIf { it.isNotEmpty() }
    }

    private fun localCalendar(): Long? {
        context.contentResolver.query(
            Calendars.CONTENT_URI, arrayOf(Calendars._ID), "${Calendars.ACCOUNT_TYPE} = ? AND ${Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.ACCOUNT_TYPE_LOCAL, Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null,
        )?.use { if (it.moveToFirst()) return it.getLong(0) }
        // The same calendar the Calendar app makes for itself (apps/Calendar CalendarRepository.kt).
        val uri = Calendars.CONTENT_URI.buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, "FutureOS").appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
        return context.contentResolver.insert(uri, ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, "FutureOS")
            put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, "FutureOS")
            put(Calendars.CALENDAR_DISPLAY_NAME, "FutureOS")
            put(Calendars.CALENDAR_COLOR, 0xFF3D7BFF.toInt())
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
            put(Calendars.OWNER_ACCOUNT, "FutureOS")
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
        })?.lastPathSegment?.toLongOrNull()
    }

    private companion object { const val HOUR = 3_600_000L }
}
