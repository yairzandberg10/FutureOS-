package com.future.music.data

import com.future.sharednav.i18n.tr

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.future.music.util.MediaScanPlan

/** גישה אמיתית ל-MediaStore.Audio של אנדרואיד - שירים אמיתיים מהמכשיר, בלי
 * DB מקומי (עקבי עם Gallery/data/MediaRepository.kt). אמנים/אלבומים נגזרים
 * ב-client מרשימת השירים השטוחה - אין צורך בטבלאות נפרדות. */
class SongRepository(private val context: Context) {

    private val artistPrefs = context.getSharedPreferences("artist_names", Context.MODE_PRIVATE)

    /**
     * שינוי שם אמן - נשמר אצלנו (המקור -> השם החדש) ולא בקבצים עצמם: עריכת
     * תגיות של קובץ ששייך לאפליקציה אחרת דורשת באנדרואיד 12 אישור במסך מגע.
     */
    fun renameArtist(originalName: String, newName: String) {
        val original = originalArtistName(originalName)
        artistPrefs.edit().apply {
            if (newName.isBlank() || newName == original) remove(original) else putString(original, newName.trim())
        }.apply()
    }

    /** השם המקורי שמאחורי שם תצוגה (אם שונה). */
    private fun originalArtistName(displayName: String): String =
        artistPrefs.all.entries.firstOrNull { it.value == displayName }?.key ?: displayName

    private fun displayArtist(raw: String): String = artistPrefs.getString(raw, null) ?: raw

    /**
     * מבקש מ-MediaScanner לסרוק את תיקיות המוזיקה/ההורדות/ההקלטות - קובץ
     * שהורד זה עתה או הועתק לא תמיד נכנס ל-MediaStore מעצמו. השינוי מגיע
     * אחר כך ל-ContentObserver והרשימה מתרעננת.
     *
     * אינקרמנטלי: נסרקים רק קבצים חדשים או שהשתנו מאז הסריקה הקודמת
     * (ר' MediaScanPlan). [force] = סריקה מלאה (כפתור "סרוק מחדש").
     */
    fun scanMediaFolders(force: Boolean = false) {
      synchronized(SCAN_LOCK) {
        val startedAt = System.currentTimeMillis()
        val root = android.os.Environment.getExternalStorageDirectory()
        val dirs = listOf("Music", "Download", "Recordings", "Podcasts", "Audiobooks", "WhatsApp/Media/WhatsApp Audio")
        val files = dirs.map { java.io.File(root, it) }.filter { it.isDirectory }.flatMap { dir ->
            dir.walkTopDown().maxDepth(4).filter { it.isFile && it.extension.lowercase() in AUDIO_EXTENSIONS }
                .map { it.absolutePath to it.lastModified() }.toList()
        }
        val stateFile = java.io.File(context.filesDir, SCAN_STATE_FILE)
        val previous = if (force) null else runCatching { MediaScanPlan.decode(stateFile.readText()) }.getOrNull()
        val paths = MediaScanPlan.pathsToScan(files, previous)
        if (paths.isNotEmpty()) {
            android.media.MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        }
        runCatching {
            stateFile.writeText(MediaScanPlan.encode(MediaScanPlan.State(startedAt, files.mapTo(HashSet()) { it.first })))
        }
      }
    }

    fun getAllSongs(): List<Song> {
        val result = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
        )
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                // לא רק IS_MUSIC: הקלטות, פודקאסטים ופורמטים שהסורק לא סימן
                // כמוזיקה (opus/ogg/amr/m4a מהורדות) לא הופיעו בכלל. מסננים
                // רק צלצולים/התראות/שעונים מעורר. וגם הודעות קוליות והקלטות שיחה:
                // "כל השירים" היה מלא בקטעי WhatsApp של 1-5 שניות עם "אמן לא ידוע".
                // קבצים מתחת ל-10 שניות ותיקיות WhatsApp/הקלטות לא נחשבים שירים.
                "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND ${MediaStore.Audio.Media.IS_ALARM} = 0 AND ${MediaStore.Audio.Media.DURATION} > 10000" +
                    " AND IFNULL(${MediaStore.MediaColumns.RELATIVE_PATH}, '') NOT LIKE ? AND IFNULL(${MediaStore.MediaColumns.RELATIVE_PATH}, '') NOT LIKE ?",
                arrayOf("%WhatsApp%", "%Recordings%"),
                "${MediaStore.Audio.Media.TITLE} ASC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(
                        Song(
                            id = id,
                            uri = uri,
                            title = cursor.getString(titleCol) ?: tr("לא ידוע"),
                            artist = displayArtist(cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: tr("אמן לא ידוע")),
                            album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() } ?: tr("אלבום לא ידוע"),
                            albumId = cursor.getLong(albumIdCol),
                            durationMs = cursor.getLong(durationCol),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("SongRepository", "Error loading songs", e)
        }
        // M-18: מיון עקבי לפי Collator עברי (ולא לפי קוד יוניקוד של SQLite)
        val collator = java.text.Collator.getInstance(java.util.Locale("he")).apply { strength = java.text.Collator.PRIMARY }
        return result.sortedWith { a, b -> collator.compare(a.title, b.title) }
    }

    companion object {
        private val SCAN_LOCK = Any()
        private const val SCAN_STATE_FILE = "media_scan_state.txt"
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr", "3gp", "wma", "mka", "mid", "midi")
    }

    fun hasAudioPermission(): Boolean {
        val perm = requiredPermission()
        return context.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun requiredPermission(): String {
        return if (Build.VERSION.SDK_INT >= 33) {
            android.Manifest.permission.READ_MEDIA_AUDIO
        } else {
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }
}
