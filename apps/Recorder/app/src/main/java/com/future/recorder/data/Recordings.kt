package com.future.recorder.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Environment
import com.future.recorder.logic.RecorderLogic
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** הקלטה שמורה - קובץ m4a בתיקיית ההקלטות של האפליקציה. */
data class Recording(
    val file: File,
    val name: String,
    val modified: Long,
    val durationMs: Long,
    val sizeBytes: Long,
)

/**
 * ההקלטות נשמרות ב-Android/data/com.future.recorder/files/Recordings - תיקייה
 * של האפליקציה שלא דורשת הרשאת אחסון, ושנמחקת יחד איתה.
 */
object Recordings {
    const val EXTENSION = RecorderLogic.EXTENSION

    /**
     * אורך כל קובץ לפי נתיב+זמן שינוי - MediaMetadataRetriever איטי. נשמר גם
     * בהעדפות, כך שהרשימה לא פותחת כל קובץ מחדש בכל כניסה לאפליקציה.
     */
    private val durations = ConcurrentHashMap<String, Long>()
    private const val DURATIONS_PREFS = "recording_durations"

    fun dir(context: Context): File =
        (context.getExternalFilesDir(Environment.DIRECTORY_RECORDINGS) ?: File(context.filesDir, "Recordings"))
            .apply { mkdirs() }

    /** כל ההקלטות, החדשה ראשונה. קורא קבצים - לא לקרוא מה-main thread. */
    fun list(context: Context): List<Recording> {
        val prefs = context.getSharedPreferences(DURATIONS_PREFS, Context.MODE_PRIVATE)
        if (durations.isEmpty()) prefs.all.forEach { (k, v) -> (v as? Long)?.let { durations[k] = it } }
        val result = dir(context).listFiles { f -> f.isFile && f.extension.equals(EXTENSION, true) && f.length() > 0 }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
            .map { f ->
                Recording(
                    file = f,
                    name = f.nameWithoutExtension,
                    modified = f.lastModified(),
                    durationMs = durationOf(f),
                    sizeBytes = f.length(),
                )
            }
        // שומרים רק את הקבצים שעדיין קיימים - המפתחות של קבצים שנמחקו או שונו מתנקים
        val live = result.map { "${it.file.path}@${it.modified}" }.toSet()
        prefs.edit().clear().apply {
            live.forEach { key -> durations[key]?.takeIf { it > 0 }?.let { putLong(key, it) } }
        }.apply()
        return result
    }

    /** כשל בקריאה לא נשמר במטמון - ניסיון חוזר בקריאה הבאה במקום 0 לנצח. */
    fun durationOf(file: File): Long {
        val key = "${file.path}@${file.lastModified()}"
        durations[key]?.let { return it }
        val duration = runCatching {
            MediaMetadataRetriever().use { r ->
                r.setDataSource(file.path)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            }
        }.getOrNull() ?: return 0L
        durations[key] = duration
        return duration
    }

    /** "הקלטה 1", "הקלטה 2"... - המספר הפנוי הבא. */
    fun newFile(context: Context): File {
        val dir = dir(context)
        val n = RecorderLogic.nextRecordingNumber(dir.listFiles().orEmpty().map { it.nameWithoutExtension })
        return File(dir, RecorderLogic.recordingFileName(n))
    }

    /** מחזיר את הקובץ החדש, או null אם השם לא חוקי או תפוס. */
    fun rename(file: File, newName: String): File? {
        val clean = RecorderLogic.sanitizeRecordingName(newName) ?: return null
        val target = File(file.parentFile, "$clean.$EXTENSION")
        // isSameFile: שינוי של אותיות גדולות/קטנות בלבד הוא אותו קובץ, לא שם תפוס.
        val sameFile = target == file || runCatching { java.nio.file.Files.isSameFile(file.toPath(), target.toPath()) }.getOrDefault(false)
        if (target.exists() && !sameFile) return null
        return if (file.renameTo(target)) target else null
    }

    fun delete(file: File): Boolean = file.delete()

    /**
     * R-36: קבצים חלקיים (.part) מהקלטה שנקטעה (התהליך נהרג באמצע). אין בהם סוף
     * קובץ ולכן הם לא ניתנים להשמעה - נמחקים, ומוחזר כמה היו כדי להודיע למשתמש.
     * לקרוא רק כשאין הקלטה פעילה, ולא מה-main thread.
     */
    fun discardInterrupted(context: Context): Int {
        val parts = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".part") }.orEmpty()
        parts.forEach { it.delete() }
        return parts.size
    }
}

/**
 * R-44: שם הקלטה מבודד לתצוגה (FSI...PDI), כך ששם שמערבב אנגלית ועברית לא מתהפך
 * ולא "מושך" איתו גרשיים וסימני פיסוק שמסביבו.
 */
fun isolated(name: String): String = RecorderLogic.isolated(name)

/** mm:ss, או h:mm:ss מעל שעה. */
fun formatDuration(ms: Long): String = RecorderLogic.formatDuration(ms)
