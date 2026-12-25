package com.future.transfer.data

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.ContentUris
import android.content.Context
import android.content.res.Configuration
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds as Kind
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.text.format.DateFormat
import android.util.Base64
import com.future.transfer.protocol.DataSource
import com.future.transfer.protocol.FileGuard
import com.future.transfer.protocol.FileMeta
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.Part
import com.future.transfer.protocol.SourceException
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.TimeZone

/** Reads the old phone. Only reads: there is no write to any of its databases anywhere in this app. */
class PhoneData(context: Context) : DataSource {
    private val context = context.applicationContext
    private val cr = this.context.contentResolver
    private val uris = HashMap<String, Uri>()

    // ---------- how much there is ----------

    fun part(kind: String): Part = runCatching {
        when (kind) {
            Kinds.CONTACTS -> Part(kind, count(ContactsContract.Contacts.CONTENT_URI))
            Kinds.CALLS -> Part(kind, count(CallLog.Calls.CONTENT_URI))
            Kinds.SMS -> Part(kind, count(Telephony.Sms.CONTENT_URI) + runCatching { count(MMS) }.getOrDefault(0))
            Kinds.CALENDAR -> Part(kind, count(CalendarContract.Events.CONTENT_URI, EVENTS))
            Kinds.SETTINGS -> Part(kind, settings().length())
            Kinds.WALLPAPER -> Part(kind, if (canReadWallpaper()) 1 else 0)
            Kinds.SOUNDS -> Part(kind, sounds().size)
            else -> media(kind) { c -> c.count to generateSequence { if (c.moveToNext()) c.getLong(2) else null }.sum() }
                .let { (n, b) -> Part(kind, n, b) }
        }
    }.getOrDefault(Part(kind, 0))

    private fun count(uri: Uri, where: String? = null): Int =
        cr.query(uri, arrayOf("_id"), where, null, null)?.use { it.count } ?: 0

    // ---------- records ----------

    override fun items(kind: String): Sequence<JSONArray> = when (kind) {
        Kinds.CONTACTS -> contacts()
        Kinds.CALLS -> calls().batches()
        Kinds.SMS -> (sms() + mms()).batches()
        Kinds.CALENDAR -> events().batches()
        Kinds.SETTINGS -> sequenceOf(JSONArray().put(settings()))
        else -> emptySequence()
    }

    /** Up to 200 records or about 1 MB at a time, so one record never holds up the rest. */
    private fun Sequence<JSONObject>.batches(): Sequence<JSONArray> = sequence {
        var batch = JSONArray()
        var size = 0
        for (o in this@batches) {
            val n = o.toString().length
            if (batch.length() > 0 && (batch.length() >= 200 || size + n > 1_000_000)) { yield(batch); batch = JSONArray(); size = 0 }
            batch.put(o)
            size += n
        }
        if (batch.length() > 0) yield(batch)
    }

    private fun rows(uri: Uri, columns: Array<String>, where: String? = null, args: Array<String>? = null, order: String? = null): Sequence<Cursor> = sequence {
        cr.query(uri, columns, where, args, order)?.use { c -> while (c.moveToNext()) yield(c) }
    }

    private fun Cursor.text(i: Int): String = if (isNull(i)) "" else getString(i).orEmpty()

    private fun contacts(): Sequence<JSONArray> = sequence<JSONObject> {
        val data = arrayOf(
            ContactsContract.Data.CONTACT_ID, ContactsContract.Data.MIMETYPE, "data1", "data2", "data3", "data4", "data5", "data6",
            ContactsContract.Data.STARRED, ContactsContract.Data.PHOTO_ID, ContactsContract.Data.DISPLAY_NAME,
        )
        var id = -1L
        var o = JSONObject()
        var hasPhoto = false
        fun close(): JSONObject? {
            if (id < 0) return null
            if (hasPhoto) photo(id)?.let { o.put("photo", it) }
            return o.takeIf { it.has("name") || it.has("phones") }
        }
        for (c in rows(ContactsContract.Data.CONTENT_URI, data, order = ContactsContract.Data.CONTACT_ID)) {
            if (c.getLong(0) != id) {
                close()?.let { yield(it) }
                id = c.getLong(0)
                o = JSONObject()
                c.text(10).takeIf { it.isNotBlank() }?.let { o.put("name", it) }
                if (c.getInt(8) == 1) o.put("star", true)
                hasPhoto = !c.isNull(9)
            }
            val v = c.text(2)
            fun add(key: String, entry: JSONObject) {
                val list = o.optJSONArray(key) ?: JSONArray().also { o.put(key, it) }
                // The same number saved by two accounts arrives once.
                if ((0 until list.length()).none { list.getJSONObject(it).toString() == entry.toString() }) list.put(entry)
            }
            when (c.text(1)) {
                Kind.StructuredName.CONTENT_ITEM_TYPE -> {
                    listOf("given" to 3, "family" to 4, "prefix" to 5, "middle" to 6, "suffix" to 7).forEach { (k, i) ->
                        c.text(i).takeIf { it.isNotBlank() }?.let { o.put(k, it) }
                    }
                }
                Kind.Phone.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) add("phones", JSONObject().put("n", v).put("t", phoneType(c.getInt(3))).put("l", c.text(4)))
                Kind.Email.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) add("emails", JSONObject().put("a", v).put("t", simpleType(c.getInt(3))).put("l", c.text(4)))
                Kind.StructuredPostal.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) add("addr", JSONObject().put("s", v).put("t", simpleType(c.getInt(3))))
                Kind.Website.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) add("urls", JSONObject().put("u", v))
                Kind.Organization.CONTENT_ITEM_TYPE -> { if (v.isNotBlank()) o.put("org", v); c.text(5).takeIf { it.isNotBlank() }?.let { o.put("title", it) } }
                Kind.Note.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) o.put("note", v)
                Kind.Nickname.CONTENT_ITEM_TYPE -> if (v.isNotBlank()) o.put("nick", v)
                Kind.Event.CONTENT_ITEM_TYPE -> if (c.getInt(3) == Kind.Event.TYPE_BIRTHDAY && v.isNotBlank()) o.put("bday", v)
            }
        }
        close()?.let { yield(it) }
    }.batches()

    private fun phoneType(t: Int) = when (t) {
        Kind.Phone.TYPE_MOBILE, Kind.Phone.TYPE_WORK_MOBILE -> "mobile"
        Kind.Phone.TYPE_HOME -> "home"
        Kind.Phone.TYPE_WORK -> "work"
        Kind.Phone.TYPE_MAIN -> "main"
        Kind.Phone.TYPE_FAX_HOME, Kind.Phone.TYPE_FAX_WORK, Kind.Phone.TYPE_OTHER_FAX -> "fax"
        else -> "other"
    }

    private fun simpleType(t: Int) = when (t) { 1 -> "home"; 2 -> "work"; else -> "other" }

    private fun photo(contactId: Long): String? = runCatching {
        val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
        val raw = ContactsContract.Contacts.openContactPhotoInputStream(cr, uri, true)?.use { it.readBytes() } ?: return null
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
        val scale = minOf(1f, 720f / maxOf(bmp.width, bmp.height))
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true) else bmp
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 85, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun calls() = rows(
        CallLog.Calls.CONTENT_URI,
        arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE, CallLog.Calls.CACHED_NAME),
        order = "${CallLog.Calls.DATE} ASC",
    ).map { c ->
        JSONObject().put("n", c.text(0)).put("d", c.getLong(1)).put("s", c.getLong(2)).put("name", c.text(4)).put(
            "t",
            when (c.getInt(3)) {
                CallLog.Calls.OUTGOING_TYPE -> "out"
                CallLog.Calls.MISSED_TYPE -> "miss"
                CallLog.Calls.REJECTED_TYPE -> "reject"
                CallLog.Calls.BLOCKED_TYPE -> "block"
                else -> "in"
            },
        )
    }

    private fun sms() = rows(
        Telephony.Sms.CONTENT_URI,
        arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
        where = "${Telephony.Sms.TYPE} <> ${Telephony.Sms.MESSAGE_TYPE_DRAFT}",
        order = "${Telephony.Sms.DATE} ASC",
    ).map { c ->
        JSONObject().put("a", c.text(0)).put("b", c.text(1)).put("d", c.getLong(2)).put("r", c.getInt(4) == 1)
            .put("t", if (c.getInt(3) == Telephony.Sms.MESSAGE_TYPE_INBOX) "in" else "out")
    }

    /** Picture messages and long group messages: the text, the pictures, and who is in them. */
    private fun mms(): Sequence<JSONObject> = sequence {
        val ids = runCatching {
            rows(MMS, arrayOf("_id", "date", "msg_box", "read"), "msg_box IN (1, 2)", null, "date ASC")
                .map { longArrayOf(it.getLong(0), it.getLong(1), it.getLong(2), it.getLong(3)) }.toList()
        }.getOrDefault(emptyList())
        for ((id, date, box, read) in ids) {
            val o = runCatching {
                // 137 = from, 151 = to
                val who = rows(Uri.parse("content://mms/$id/addr"), arrayOf("address", "type"), if (box == 1L) "type = 137" else "type = 151", null)
                    .map { it.text(0) }.filter { it.isNotBlank() && it != "insert-address-token" }.distinct().toList()
                val text = StringBuilder()
                val pictures = JSONArray()
                var room = 2_000_000
                for (p in rows(Uri.parse("content://mms/part"), arrayOf("_id", "ct", "text"), "mid = ?", arrayOf("$id"))) {
                    val ct = p.text(1)
                    val part = Uri.parse("content://mms/part/${p.getLong(0)}")
                    if (ct == "text/plain") {
                        val t = p.text(2).ifEmpty { runCatching { cr.openInputStream(part)?.use { String(it.readBytes()) } }.getOrNull().orEmpty() }
                        if (t.isNotEmpty()) { if (text.isNotEmpty()) text.append('\n'); text.append(t) }
                    } else if (ct.startsWith("image/")) {
                        val b = cr.openInputStream(part)?.use { it.readBytes() } ?: continue
                        if (b.size * 4 / 3 > room) continue
                        room -= b.size * 4 / 3
                        pictures.put(JSONObject().put("ct", ct).put("b", Base64.encodeToString(b, Base64.NO_WRAP)))
                    }
                }
                if (who.isEmpty() || (text.isEmpty() && pictures.length() == 0)) null
                else JSONObject().put("mms", true).put("a", who.joinToString(",")).put("b", text.toString()).put("d", date * 1000)
                    .put("t", if (box == 1L) "in" else "out").put("r", read == 1L).put("parts", pictures)
            }.getOrNull()
            if (o != null) yield(o)
        }
    }

    private fun events(): Sequence<JSONObject> = sequence {
        val columns = arrayOf(
            "_id", CalendarContract.Events.TITLE, CalendarContract.Events.DESCRIPTION, CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.ALL_DAY, CalendarContract.Events.RRULE,
            CalendarContract.Events.DURATION, CalendarContract.Events.EVENT_TIMEZONE, CalendarContract.Events.EXDATE,
            CalendarContract.Events.ORIGINAL_ID, CalendarContract.Events.ORIGINAL_INSTANCE_TIME, CalendarContract.Events.STATUS,
        )
        // A changed or cancelled day of a repeating event is its own row; the repeating one must skip that day.
        val skipped = HashMap<Long, MutableList<Long>>()
        for (c in rows(CalendarContract.Events.CONTENT_URI, columns, "$EVENTS AND ${CalendarContract.Events.ORIGINAL_ID} IS NOT NULL")) {
            if (!c.isNull(12)) skipped.getOrPut(c.getLong(11)) { ArrayList() } += c.getLong(12)
        }
        for (c in rows(CalendarContract.Events.CONTENT_URI, columns, EVENTS, null, CalendarContract.Events.DTSTART)) {
            if (c.getInt(13) == CalendarContract.Events.STATUS_CANCELED && !c.isNull(13)) continue
            val id = c.getLong(0)
            val alerts = runCatching {
                rows(CalendarContract.Reminders.CONTENT_URI, arrayOf(CalendarContract.Reminders.MINUTES), "event_id = ?", arrayOf("$id")).map { it.getInt(0) }.toList()
            }.getOrDefault(emptyList())
            yield(
                JSONObject().put("title", c.text(1)).put("desc", c.text(2)).put("loc", c.text(3)).put("start", c.getLong(4))
                    .put("end", if (c.isNull(5)) JSONObject.NULL else c.getLong(5)).put("allDay", c.getInt(6) == 1)
                    .put("rrule", c.text(7)).put("dur", c.text(8)).put("tz", c.text(9).ifEmpty { TimeZone.getDefault().id })
                    .put("exdate", c.text(10)).put("skip", JSONArray(skipped[id].orEmpty())).put("alerts", JSONArray(alerts))
            )
        }
    }

    // ---------- settings ----------

    /** Every setting an app may read and the new phone has too. What can't be read simply isn't there. */
    fun settings(): JSONObject {
        val o = JSONObject()
        fun put(key: String, value: () -> Any?) { runCatching(value).getOrNull()?.let { o.put(key, it) } }
        fun system(key: String) = Settings.System.getString(cr, key)?.toIntOrNull()
        val config = context.resources.configuration
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun volume(stream: Int) = audio.getStreamVolume(stream).toDouble() / audio.getStreamMaxVolume(stream)
        put("lang") { Locale.getDefault().toLanguageTag() }
        put("tz") { TimeZone.getDefault().id }
        put("autoTime") { Settings.Global.getInt(cr, Settings.Global.AUTO_TIME) == 1 }
        put("autoZone") { Settings.Global.getInt(cr, Settings.Global.AUTO_TIME_ZONE) == 1 }
        put("h24") { DateFormat.is24HourFormat(context) }
        put("dark") { config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
        put("font") { config.fontScale.toDouble() }
        put("bright") { system(Settings.System.SCREEN_BRIGHTNESS)?.let { it / 255.0 }?.takeIf { it <= 1.0 } }
        put("autoBright") { system(Settings.System.SCREEN_BRIGHTNESS_MODE)?.let { it == 1 } }
        put("timeout") { system(Settings.System.SCREEN_OFF_TIMEOUT) }
        put("ringer") { when (audio.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "silent"; AudioManager.RINGER_MODE_VIBRATE -> "vibrate"; else -> "normal" } }
        put("volRing") { volume(AudioManager.STREAM_RING) }
        put("volAlarm") { volume(AudioManager.STREAM_ALARM) }
        put("volMedia") { volume(AudioManager.STREAM_MUSIC) }
        put("volCall") { volume(AudioManager.STREAM_VOICE_CALL) }
        put("vibrateRing") { system("vibrate_when_ringing")?.let { it == 1 } }
        put("dtmf") { system(Settings.System.DTMF_TONE_WHEN_DIALING)?.let { it == 1 } }
        put("keySounds") { system(Settings.System.SOUND_EFFECTS_ENABLED)?.let { it == 1 } }
        put("haptic") { system(Settings.System.HAPTIC_FEEDBACK_ENABLED)?.let { it == 1 } }
        put("name") { Settings.Global.getString(cr, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } }
        put("invert") { Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED) == 1 }
        return o
    }

    // ---------- files ----------

    override fun files(kind: String): Sequence<List<FileMeta>> = when (kind) {
        Kinds.SOUNDS -> sequenceOf(sounds())
        Kinds.WALLPAPER -> sequenceOf(wallpapers())
        else -> mediaFiles(kind).chunked(100)
    }

    override fun open(kind: String, file: FileMeta): InputStream? {
        val uri = uris[file.uid] ?: return null
        val stream = try { cr.openInputStream(uri) } catch (e: Exception) { throw SourceException(e) } ?: return null
        return object : FilterInputStream(stream) {
            override fun read(b: ByteArray, off: Int, len: Int) = try { super.read(b, off, len) } catch (e: IOException) { throw SourceException(e) }
        }
    }

    private fun <T> media(kind: String, use: (Cursor) -> T): T {
        val external = if (Build.VERSION.SDK_INT >= 29) MediaStore.VOLUME_EXTERNAL else "external"
        val (uri, where) = when (kind) {
            Kinds.PHOTOS -> MediaStore.Images.Media.getContentUri(external) to null
            Kinds.VIDEOS -> MediaStore.Video.Media.getContentUri(external) to null
            Kinds.MUSIC -> MediaStore.Audio.Media.getContentUri(external) to "${MediaStore.Audio.Media.IS_MUSIC} <> 0"
            else -> MediaStore.Files.getContentUri(external) to DOCS.joinToString(" OR ") { "_display_name LIKE '%.$it'" }
        }
        val folder = if (kind == Kinds.PHOTOS || kind == Kinds.VIDEOS) "bucket_display_name" else "_display_name"
        return cr.query(uri, arrayOf("_id", "_display_name", "_size", "date_modified", folder), where, null, "date_modified DESC")!!.use(use)
    }

    private fun mediaFiles(kind: String): Sequence<FileMeta> {
        val external = if (Build.VERSION.SDK_INT >= 29) MediaStore.VOLUME_EXTERNAL else "external"
        val base = when (kind) {
            Kinds.PHOTOS -> MediaStore.Images.Media.getContentUri(external)
            Kinds.VIDEOS -> MediaStore.Video.Media.getContentUri(external)
            Kinds.MUSIC -> MediaStore.Audio.Media.getContentUri(external)
            else -> MediaStore.Files.getContentUri(external)
        }
        return media(kind) { c ->
            var n = 0
            generateSequence { if (c.moveToNext()) c else null }.mapNotNull {
                val name = c.text(1)
                if (name.isEmpty() || c.getLong(2) <= 0 || !FileGuard.nameAllowed(kind, name)) return@mapNotNull null
                val uid = "$kind/${c.getLong(0)}/${c.getLong(3)}"
                var uri = ContentUris.withAppendedId(base, c.getLong(0))
                // Without this Android removes the place a photo was taken from the copy.
                if (Build.VERSION.SDK_INT >= 29 && kind == Kinds.PHOTOS && granted(android.Manifest.permission.ACCESS_MEDIA_LOCATION)) {
                    uri = MediaStore.setRequireOriginal(uri)
                }
                uris[uid] = uri
                FileMeta(n++, name, c.getLong(2), c.getLong(3) * 1000, uid, if (kind == Kinds.PHOTOS || kind == Kinds.VIDEOS) c.text(4) else "")
            }.toList()
        }.asSequence()
    }

    private fun granted(p: String) = context.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The ringtone, message sound and alarm sound in use now, as files. */
    private fun sounds(): List<FileMeta> = listOf(
        RingtoneManager.TYPE_RINGTONE to "ringtone", RingtoneManager.TYPE_NOTIFICATION to "notification", RingtoneManager.TYPE_ALARM to "alarm",
    ).mapIndexedNotNull { i, (type, role) ->
        runCatching {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(context, type) ?: return@mapIndexedNotNull null
            val title = RingtoneManager.getRingtone(context, uri)?.getTitle(context)?.takeIf { it.isNotBlank() } ?: role
            val ext = when (cr.getType(uri)) {
                "audio/mpeg" -> "mp3"; "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"; "audio/x-wav", "audio/wav" -> "wav"; "audio/flac" -> "flac"
                "audio/midi" -> "mid"; "audio/amr" -> "amr"; else -> "ogg"
            }
            val size = cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: return@mapIndexedNotNull null
            val uid = "sound/$role/$uri"
            uris[uid] = uri
            FileMeta(i, "$title.$ext", size, 0, uid, role = role)
        }.getOrNull()
    }

    /** Android 13 and up shows another app only the default picture, unless it may read all files. */
    private fun canReadWallpaper() = Build.VERSION.SDK_INT < 33 || Environment.isExternalStorageManager()

    @SuppressLint("MissingPermission")
    private fun wallpapers(): List<FileMeta> {
        if (!canReadWallpaper()) return emptyList()
        val wm = WallpaperManager.getInstance(context)
        if (wm.wallpaperInfo != null) return emptyList() // a live wallpaper is an app
        val dir = File(context.cacheDir, "wallpaper").apply { deleteRecursively(); mkdirs() }
        val out = ArrayList<FileMeta>()
        fun add(role: String, bmp: Bitmap?) {
            if (bmp == null) return
            val f = File(dir, "$role.jpg")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            val uid = "wallpaper/$role/${f.length()}"
            uris[uid] = Uri.fromFile(f)
            out += FileMeta(out.size, "wallpaper-$role.jpg", f.length(), 0, uid, role = role)
        }
        add("home", runCatching { (wm.drawable as? BitmapDrawable)?.bitmap }.getOrNull())
        add("lock", runCatching { wm.getWallpaperFile(WallpaperManager.FLAG_LOCK)?.use { BitmapFactory.decodeFileDescriptor(it.fileDescriptor) } }.getOrNull())
        return out
    }

    fun clearTemporary() { File(context.cacheDir, "wallpaper").deleteRecursively() }

    companion object {
        private val MMS = Uri.parse("content://mms")
        /** Own calendars only (500 = may add to it): holiday and birthday calendars are made again by the new phone. */
        private const val EVENTS = "deleted = 0 AND calendar_access_level >= 500"
        private val DOCS = listOf("pdf", "txt", "rtf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "csv", "epub", "vcf", "ics")
    }
}
