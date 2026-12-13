package com.future.settings.backup

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.Settings
import android.provider.Telephony
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

/**
 * מה נכנס לגיבוי ואיך הוא חוזר. כל חלק עומד בפני עצמו: חלק בלי הרשאה או שנכשל מדלגים עליו
 * ומדווחים, ושאר החלקים ממשיכים. השחזור מוסיף רק מה שחסר, כך ששחזור חוזר לא יוצר כפילויות.
 *
 * בגרסה הזו: אנשי קשר, הודעות SMS, יומן שיחות, אירועי יומן ומספר הגדרות מערכת.
 * הפתקים והמשימות עוד לא, כי האפליקציות שלהן לא חושפות את הנתונים לאפליקציה אחרת.
 */
object BackupData {
    const val FORMAT = 1

    /** ההרשאות שהגיבוי והשחזור צריכים. */
    val PERMISSIONS = arrayOf(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.WRITE_CALL_LOG,
        Manifest.permission.READ_SMS,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR,
    )

    /** הגדרות מערכת שעוברות לטלפון חדש. רק מה שבטוח להעתיק בין מכשירים. */
    private val SYSTEM_KEYS = listOf(
        Settings.System.SCREEN_OFF_TIMEOUT,
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        Settings.System.FONT_SCALE,
        Settings.System.HAPTIC_FEEDBACK_ENABLED,
        Settings.System.DTMF_TONE_WHEN_DIALING,
        Settings.System.SOUND_EFFECTS_ENABLED,
        "time_12_24",
    )

    data class Counts(val parts: Map<String, Int>, val skipped: List<String>)

    fun missingPermissions(context: Context): List<String> =
        PERMISSIONS.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

    private fun granted(context: Context, p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    // ---------- איסוף ----------

    fun collect(context: Context): Pair<JSONObject, Counts> {
        val root = JSONObject().put("v", FORMAT).put("created_at", System.currentTimeMillis())
        val counts = mutableMapOf<String, Int>()
        val skipped = mutableListOf<String>()
        fun part(name: String, permission: String?, block: () -> JSONArray) {
            if (permission != null && !granted(context, permission)) { skipped += name; return }
            val arr = runCatching(block).getOrNull()
            if (arr == null) { skipped += name; return }
            root.put(name, arr)
            counts[name] = arr.length()
        }
        part("contacts", Manifest.permission.READ_CONTACTS) { contacts(context) }
        part("sms", Manifest.permission.READ_SMS) { sms(context) }
        part("calls", Manifest.permission.READ_CALL_LOG) { calls(context) }
        part("events", Manifest.permission.READ_CALENDAR) { events(context) }
        part("settings", null) { systemSettings(context) }
        return root to Counts(counts, skipped)
    }

    private fun contacts(context: Context): JSONArray {
        val byRaw = linkedMapOf<Long, JSONObject>()
        fun entry(id: Long) = byRaw.getOrPut(id) { JSONObject().put("phones", JSONArray()).put("emails", JSONArray()) }
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.RAW_CONTACT_ID, ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA3, ContactsContract.Data.STARRED),
            "${ContactsContract.Data.MIMETYPE} IN (?, ?, ?)",
            arrayOf(StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val e = entry(c.getLong(0))
                val value = c.getString(2) ?: continue
                when (c.getString(1)) {
                    StructuredName.CONTENT_ITEM_TYPE -> e.put("name", value).put("starred", c.getInt(5) == 1)
                    Phone.CONTENT_ITEM_TYPE -> e.getJSONArray("phones").put(JSONObject().put("n", value).put("t", c.getInt(3)).put("l", c.getString(4) ?: ""))
                    Email.CONTENT_ITEM_TYPE -> e.getJSONArray("emails").put(JSONObject().put("a", value).put("t", c.getInt(3)))
                }
            }
        }
        return JSONArray().apply {
            byRaw.values.filter { it.has("name") || it.getJSONArray("phones").length() > 0 }.forEach { put(it) }
        }
    }

    private fun sms(context: Context): JSONArray = JSONArray().apply {
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
            null, null, "${Telephony.Sms.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                put(JSONObject().put("a", c.getString(0) ?: "").put("b", c.getString(1) ?: "").put("d", c.getLong(2)).put("t", c.getInt(3)).put("r", c.getInt(4)))
            }
        }
    }

    private fun calls(context: Context): JSONArray = JSONArray().apply {
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE, CallLog.Calls.CACHED_NAME),
            null, null, "${CallLog.Calls.DATE} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                put(JSONObject().put("n", c.getString(0) ?: "").put("d", c.getLong(1)).put("s", c.getLong(2)).put("t", c.getInt(3)).put("name", c.getString(4) ?: ""))
            }
        }
    }

    private fun events(context: Context): JSONArray = JSONArray().apply {
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(
                CalendarContract.Events.TITLE, CalendarContract.Events.DESCRIPTION, CalendarContract.Events.EVENT_LOCATION,
                CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.ALL_DAY,
                CalendarContract.Events.RRULE, CalendarContract.Events.DURATION, CalendarContract.Events.EVENT_TIMEZONE,
            ),
            "${CalendarContract.Events.DELETED} = 0", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                put(
                    JSONObject()
                        .put("title", c.getString(0) ?: "").put("desc", c.getString(1) ?: "").put("loc", c.getString(2) ?: "")
                        .put("start", c.getLong(3)).put("end", if (c.isNull(4)) JSONObject.NULL else c.getLong(4))
                        .put("allDay", c.getInt(5)).put("rrule", c.getString(6) ?: "").put("dur", c.getString(7) ?: "")
                        .put("tz", c.getString(8) ?: TimeZone.getDefault().id)
                )
            }
        }
    }

    private fun systemSettings(context: Context): JSONArray = JSONArray().apply {
        SYSTEM_KEYS.forEach { key ->
            Settings.System.getString(context.contentResolver, key)?.let { put(JSONObject().put("k", key).put("v", it)) }
        }
    }

    // ---------- שחזור ----------

    fun restore(context: Context, root: JSONObject): Counts {
        val counts = mutableMapOf<String, Int>()
        val skipped = mutableListOf<String>()
        fun part(name: String, permission: String?, block: (JSONArray) -> Int) {
            val arr = root.optJSONArray(name) ?: return
            if (permission != null && !granted(context, permission)) { skipped += name; return }
            val n = runCatching { block(arr) }.getOrNull()
            if (n == null) skipped += name else counts[name] = n
        }
        part("contacts", Manifest.permission.WRITE_CONTACTS) { restoreContacts(context, it) }
        part("sms", null) { restoreSms(context, it) }
        part("calls", Manifest.permission.WRITE_CALL_LOG) { restoreCalls(context, it) }
        part("events", Manifest.permission.WRITE_CALENDAR) { restoreEvents(context, it) }
        part("settings", null) { restoreSettings(context, it) }
        return Counts(counts, skipped)
    }

    private fun digits(n: String) = n.filter { it.isDigit() }.takeLast(9)

    private fun restoreContacts(context: Context, arr: JSONArray): Int {
        // מפתח לזיהוי כפילות: שם + 9 הספרות האחרונות של המספר הראשון
        val existing = HashSet<String>()
        contacts(context).let { now ->
            for (i in 0 until now.length()) existing += contactKey(now.getJSONObject(i))
        }
        var added = 0
        val ops = ArrayList<ContentProviderOperation>()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            if (!existing.add(contactKey(c))) continue
            val back = ops.size
            ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .withValue(ContactsContract.RawContacts.STARRED, if (c.optBoolean("starred")) 1 else 0)
                .build()
            c.optString("name").takeIf { it.isNotBlank() }?.let { name ->
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                    .withValue(ContactsContract.Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                    .withValue(StructuredName.DISPLAY_NAME, name)
                    .build()
            }
            val phones = c.optJSONArray("phones") ?: JSONArray()
            for (j in 0 until phones.length()) {
                val p = phones.getJSONObject(j)
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                    .withValue(ContactsContract.Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                    .withValue(Phone.NUMBER, p.optString("n"))
                    .withValue(Phone.TYPE, p.optInt("t", Phone.TYPE_MOBILE))
                    .withValue(Phone.LABEL, p.optString("l"))
                    .build()
            }
            val emails = c.optJSONArray("emails") ?: JSONArray()
            for (j in 0 until emails.length()) {
                val e = emails.getJSONObject(j)
                ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                    .withValue(ContactsContract.Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                    .withValue(Email.ADDRESS, e.optString("a"))
                    .withValue(Email.TYPE, e.optInt("t", Email.TYPE_OTHER))
                    .build()
            }
            added++
            // אצוות קטנות, כדי שאיש קשר פגום אחד לא יפיל את כולם ושהעסקה לא תהיה גדולה מדי
            if (ops.size > 300) {
                context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                ops.clear()
            }
        }
        if (ops.isNotEmpty()) context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return added
    }

    private fun contactKey(c: JSONObject): String {
        val first = c.optJSONArray("phones")?.takeIf { it.length() > 0 }?.getJSONObject(0)?.optString("n") ?: ""
        return c.optString("name").trim().lowercase() + "|" + digits(first)
    }

    /**
     * כתיבת SMS שמורה לאפליקציית ההודעות הראשית. Settings היא אפליקציית מערכת עם MANAGE_APP_OPS_MODES,
     * ולכן היא פותחת לעצמה את WRITE_SMS לזמן השחזור בלבד, וסוגרת מיד אחריו.
     */
    @SuppressLint("DiscouragedPrivateApi")
    private fun restoreSms(context: Context, arr: JSONArray): Int {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val setMode = AppOpsManager::class.java.getMethod("setMode", String::class.java, Int::class.javaPrimitiveType, String::class.java, Int::class.javaPrimitiveType)
        setMode.invoke(ops, "android:write_sms", Process.myUid(), context.packageName, AppOpsManager.MODE_ALLOWED)
        try {
            val existing = HashSet<String>()
            context.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE), null, null, null)?.use { c ->
                while (c.moveToNext()) existing += digits(c.getString(0) ?: "") + "|" + c.getLong(1)
            }
            var added = 0
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                if (!existing.add(digits(m.optString("a")) + "|" + m.optLong("d"))) continue
                val values = ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, m.optString("a"))
                    put(Telephony.Sms.BODY, m.optString("b"))
                    put(Telephony.Sms.DATE, m.optLong("d"))
                    put(Telephony.Sms.TYPE, m.optInt("t", Telephony.Sms.MESSAGE_TYPE_INBOX))
                    put(Telephony.Sms.READ, m.optInt("r", 1))
                    put(Telephony.Sms.SEEN, 1)
                }
                if (context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values) != null) added++
            }
            return added
        } finally {
            runCatching { setMode.invoke(ops, "android:write_sms", Process.myUid(), context.packageName, AppOpsManager.MODE_DEFAULT) }
        }
    }

    private fun restoreCalls(context: Context, arr: JSONArray): Int {
        val existing = HashSet<String>()
        context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE), null, null, null)?.use { c ->
            while (c.moveToNext()) existing += digits(c.getString(0) ?: "") + "|" + c.getLong(1)
        }
        var added = 0
        for (i in 0 until arr.length()) {
            val call = arr.getJSONObject(i)
            if (!existing.add(digits(call.optString("n")) + "|" + call.optLong("d"))) continue
            val values = ContentValues().apply {
                put(CallLog.Calls.NUMBER, call.optString("n"))
                put(CallLog.Calls.DATE, call.optLong("d"))
                put(CallLog.Calls.DURATION, call.optLong("s"))
                put(CallLog.Calls.TYPE, call.optInt("t", CallLog.Calls.INCOMING_TYPE))
                put(CallLog.Calls.CACHED_NAME, call.optString("name"))
                put(CallLog.Calls.NEW, 0)
            }
            if (context.contentResolver.insert(CallLog.Calls.CONTENT_URI, values) != null) added++
        }
        return added
    }

    private fun restoreEvents(context: Context, arr: JSONArray): Int {
        val calendarId = localCalendar(context) ?: return 0
        val existing = HashSet<String>()
        context.contentResolver.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART), "${CalendarContract.Events.DELETED} = 0", null, null)?.use { c ->
            while (c.moveToNext()) existing += (c.getString(0) ?: "") + "|" + c.getLong(1)
        }
        var added = 0
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            if (!existing.add(e.optString("title") + "|" + e.optLong("start"))) continue
            val rrule = e.optString("rrule")
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, e.optString("title"))
                put(CalendarContract.Events.DESCRIPTION, e.optString("desc"))
                put(CalendarContract.Events.EVENT_LOCATION, e.optString("loc"))
                put(CalendarContract.Events.DTSTART, e.optLong("start"))
                put(CalendarContract.Events.ALL_DAY, e.optInt("allDay"))
                put(CalendarContract.Events.EVENT_TIMEZONE, e.optString("tz").ifBlank { TimeZone.getDefault().id })
                // אירוע חוזר נשמר עם RRULE ו-DURATION; אירוע רגיל עם DTEND
                if (rrule.isNotBlank()) {
                    put(CalendarContract.Events.RRULE, rrule)
                    put(CalendarContract.Events.DURATION, e.optString("dur").ifBlank { "PT1H" })
                } else {
                    put(CalendarContract.Events.DTEND, if (e.isNull("end")) e.optLong("start") + 3_600_000L else e.optLong("end"))
                }
            }
            if (context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) != null) added++
        }
        return added
    }

    /** היומן המקומי הראשון שאפשר לכתוב אליו, או יומן "FutureOS" מקומי חדש. */
    private fun localCalendar(context: Context): Long? {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.ACCOUNT_TYPE} = ? AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.ACCOUNT_TYPE_LOCAL, CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            null,
        )?.use { c -> if (c.moveToFirst()) return c.getLong(0) }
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
        return context.contentResolver.insert(uri, values)?.lastPathSegment?.toLongOrNull()
    }

    private fun restoreSettings(context: Context, arr: JSONArray): Int {
        var n = 0
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val key = o.optString("k")
            // רק מפתחות מהרשימה; קובץ גיבוי לא יכול לשנות הגדרה אחרת
            if (key !in SYSTEM_KEYS) continue
            if (runCatching { Settings.System.putString(context.contentResolver, key, o.optString("v")) }.getOrDefault(false)) n++
        }
        return n
    }
}
