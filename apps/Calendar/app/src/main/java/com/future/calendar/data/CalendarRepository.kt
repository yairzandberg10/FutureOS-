package com.future.calendar.data

import com.future.sharednav.i18n.tr

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class UserCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val color: Int,
    val isVisible: Boolean,
    val isWritable: Boolean
)

data class CalendarEvent(
    val id: Long,
    val calendarId: Long,
    val title: String,
    val description: String,
    val location: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val color: Int,
    /** אירוע חוזר (יש לו RRULE) - עריכת זמנים ומחיקה חלים על כל הסדרה. */
    val isRecurring: Boolean = false
) {
    val startDate: LocalDate get() = Instant.ofEpochMilli(startMillis).atZone(if (allDay) ZoneId.of("UTC") else ZoneId.systemDefault()).toLocalDate()
    val endDate: LocalDate get() = Instant.ofEpochMilli(endMillis).atZone(if (allDay) ZoneId.of("UTC") else ZoneId.systemDefault()).toLocalDate()

    /**
     * כל הימים שהאירוע תופס. קודם אירוע רב-יומי (כנס, חופשה) הופיע רק ביום
     * הראשון שלו. הסוף בלעדי: אירוע כל-היום נגמר בחצות של היום שאחריו, ואירוע
     * שנגמר בדיוק בחצות לא "גולש" ליום הבא.
     */
    val days: List<LocalDate> get() {
        val zone = if (allDay) ZoneId.of("UTC") else ZoneId.systemDefault()
        val end = Instant.ofEpochMilli(endMillis).atZone(zone)
        var last = end.toLocalDate()
        if (endMillis > startMillis && end.toLocalTime() == java.time.LocalTime.MIDNIGHT) last = last.minusDays(1)
        if (last.isBefore(startDate)) return listOf(startDate)
        // תקרה - אירוע ארוך מאוד לא יפוצל לאלפי ימים
        return generateSequence(startDate) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.take(62).toList()
    }
}

/** תדירות חזרה של אירוע, וה-RRULE (RFC 5545) שהיא נשמרת בו. */
enum class EventRepeat(val label: String, val rrule: String?) {
    NONE(tr("לא חוזר"), null),
    DAILY(tr("כל יום"), "FREQ=DAILY"),
    WEEKLY(tr("כל שבוע"), "FREQ=WEEKLY"),
    MONTHLY(tr("כל חודש"), "FREQ=MONTHLY"),
    YEARLY(tr("כל שנה"), "FREQ=YEARLY");

    fun next(): EventRepeat = entries[(ordinal + 1) % entries.size]
}

/**
 * אירוע חוזר נשמר עם RRULE ו-DURATION, ובלי DTEND - זו הדרישה של ספק לוח
 * השנה (עם DTEND הוא דוחה את ההוספה). אירוע כל-היום נמדד בימים.
 */
private fun ContentValues.putTiming(startMillis: Long, endMillis: Long, allDay: Boolean, repeat: EventRepeat) {
    put(CalendarContract.Events.DTSTART, startMillis)
    if (repeat.rrule == null) {
        put(CalendarContract.Events.DTEND, endMillis)
        putNull(CalendarContract.Events.RRULE)
        putNull(CalendarContract.Events.DURATION)
    } else {
        putNull(CalendarContract.Events.DTEND)
        put(CalendarContract.Events.RRULE, repeat.rrule)
        val seconds = ((endMillis - startMillis) / 1000).coerceAtLeast(60)
        put(CalendarContract.Events.DURATION, if (allDay) "P${(seconds / 86400).coerceAtLeast(1)}D" else "P${seconds}S")
    }
    put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
    // אירוע כל-היום חייב להיות ב-UTC (הזמנים עצמם הם חצות UTC)
    put(CalendarContract.Events.EVENT_TIMEZONE, if (allDay) "UTC" else java.util.TimeZone.getDefault().id)
}

/** גישה אמיתית לספק לוח השנה של אנדרואיד (CalendarContract) - בלי נתונים מדומים. */
class CalendarRepository(private val context: Context) {

    fun hasCalendarPermission(): Boolean {
        return context.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun getCalendars(): List<UserCalendar> {
        val result = mutableListOf<UserCalendar>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        try {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(
                        UserCalendar(
                            id = cursor.getLong(0),
                            displayName = cursor.getString(1) ?: "",
                            accountName = cursor.getString(2) ?: "",
                            color = cursor.getInt(3),
                            isVisible = cursor.getInt(4) == 1,
                            isWritable = cursor.getInt(5) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("CalendarRepository", "Error loading calendars", e)
        }
        return result
    }

    /** לוח השנה הראשי שאירועים חדשים נוצרים בו כברירת מחדל - הראשון הניתן לכתיבה. */
    fun getDefaultWritableCalendarId(): Long? {
        // קודם לוח גלוי שאפשר לכתוב בו. לוח לקריאה בלבד (חגים, ימי הולדת) לא
        // מתאים - ההוספה אליו נכשלת - אז הוא כבר לא ברירת מחדל אחרונה.
        val calendars = getCalendars()
        return calendars.firstOrNull { it.isWritable && it.isVisible }?.id
            ?: calendars.firstOrNull { it.isWritable }?.id
            // טלפון סגור בלי חשבון: אנדרואיד לא יוצר יומן מקומי לבד, ואז אי אפשר היה לשמור אף אירוע
            ?: createLocalCalendar()
    }

    /** יוצר יומן מקומי "FutureOS" (אותו יומן שהשחזור מגיבוי ב-Settings יוצר). */
    private fun createLocalCalendar(): Long? = try {
        val uri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, "FutureOS")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, "FutureOS")
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, "FutureOS")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "FutureOS")
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF3D7BFF.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, "FutureOS")
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        context.contentResolver.insert(uri, values)?.lastPathSegment?.toLongOrNull()
    } catch (e: Exception) {
        android.util.Log.e("CalendarRepository", "Error creating local calendar", e)
        null
    }

    /** שולף אירועים בטווח נתון תוך הרחבת אירועים חוזרים, דרך טבלת Instances -
     * אותה טבלה שאפליקציית לוח השנה של אנדרואיד עצמה משתמשת בה. */
    fun getEventsInRange(startMillis: Long, endMillis: Long): List<CalendarEvent> {
        val result = mutableListOf<CalendarEvent>()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.RRULE
        )
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, startMillis)
        ContentUris.appendId(builder, endMillis)
        try {
            // רק לוחות גלויים - לוח שהמשתמש הסתיר הופיע כאן בכל זאת.
            val visibleOnly = "${CalendarContract.Instances.VISIBLE} = 1"
            context.contentResolver.query(builder.build(), projection, visibleOnly, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(
                        CalendarEvent(
                            id = cursor.getLong(0),
                            calendarId = cursor.getLong(1),
                            title = cursor.getString(2) ?: tr("(ללא כותרת)"),
                            description = cursor.getString(3) ?: "",
                            location = cursor.getString(4) ?: "",
                            startMillis = cursor.getLong(5),
                            endMillis = cursor.getLong(6),
                            allDay = cursor.getInt(7) == 1,
                            color = cursor.getInt(8),
                            isRecurring = !cursor.getString(9).isNullOrBlank()
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("CalendarRepository", "Error loading events", e)
        }
        return result
    }

    fun addEvent(
        calendarId: Long,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        repeat: EventRepeat = EventRepeat.NONE
    ): Long? {
        return try {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, description)
                put(CalendarContract.Events.EVENT_LOCATION, location)
                putTiming(startMillis, endMillis, allDay, repeat)
            }
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            uri?.lastPathSegment?.toLongOrNull()
        } catch (e: Exception) {
            android.util.Log.e("CalendarRepository", "Error adding event", e)
            null
        }
    }

    fun updateEvent(
        eventId: Long,
        title: String,
        description: String,
        location: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        recurring: Boolean = false,
        repeat: EventRepeat = EventRepeat.NONE
    ): Boolean {
        return try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val values = ContentValues().apply {
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, description)
                put(CalendarContract.Events.EVENT_LOCATION, location)
                // באירוע חוזר DTEND אסור (יש DURATION) והספק דחה את כל העדכון, ו-
                // DTSTART של המופע שנערך היה מזיז את תחילת כל הסדרה. בסדרה נערכים
                // רק הטקסטים.
                // אירוע רגיל שהמשתמש הפך לחוזר מקבל כאן את ה-RRULE.
                if (!recurring) putTiming(startMillis, endMillis, allDay, repeat)
            }
            context.contentResolver.update(uri, values, null, null) > 0
        } catch (e: Exception) {
            android.util.Log.e("CalendarRepository", "Error updating event", e)
            false
        }
    }

    fun deleteEvent(eventId: Long): Boolean {
        return try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null) > 0
        } catch (e: Exception) {
            android.util.Log.e("CalendarRepository", "Error deleting event", e)
            false
        }
    }
}
