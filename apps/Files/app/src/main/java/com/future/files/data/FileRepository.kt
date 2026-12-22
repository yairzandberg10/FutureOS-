package com.future.files.data

import com.future.sharednav.i18n.tr

import com.future.files.logic.FileRules
import com.future.files.logic.EntrySort
import com.future.files.logic.FileSorting
import java.io.File
import java.nio.file.Files as NioFiles

data class FileEntry(val file: File, val isDirectory: Boolean, val sizeBytes: Long)

enum class FileCategory { TEXT, IMAGE, AUDIO, PDF, VIDEO, APK, OTHER }

/** תיקיות שהמשתמש לעולם לא צריך לגעת בהן - נתוני אפליקציות פנימיים, תיקיות
 * גיבוי של המערכת, וכל תיקייה עם נקודה בתחילת השם (מוסתרת מוסכמתית). */
private val ROOT_HIDDEN_NAMES = setOf(
    "Android", "LOST.DIR", "System Volume Information", ".thumbnails", ".trashed", ".stfolder"
)

/** שמות התיקיות הסטנדרטיות שאנדרואיד יוצר באחסון החיצוני, מוצגות למשתמש
 * בעברית. השם האמיתי במערכת הקבצים לא משתנה (רק התצוגה) - כך שאפליקציות
 * אחרות שכותבות/קוראות מהתיקיות האלה לפי השם האנגלי הסטנדרטי (למשל מצלמה
 * שכותבת ל-DCIM) ימשיכו לעבוד כרגיל. */
private val ROOT_FOLDER_DISPLAY_NAMES = mapOf(
    "Download" to "הורדות",
    "Downloads" to "הורדות",
    "DCIM" to "מצלמה",
    "Pictures" to "תמונות",
    "Documents" to "מסמכים",
    "Music" to "מוזיקה",
    "Movies" to "סרטונים",
    "Alarms" to "התראות שעון",
    "Notifications" to "צלילי התראה",
    "Podcasts" to "פודקאסטים",
    "Ringtones" to "רינגטונים",
    "Screenshots" to "צילומי מסך",
    "Audiobooks" to "ספרי שמע",
    "Recordings" to "הקלטות",
    "WhatsApp" to "וואטסאפ",
    "Telegram" to "טלגרם",
    "Bluetooth" to "בלוטות'"
)

/** שם התצוגה של תיקייה: מתורגם לעברית אם זו תיקיית-שורש מוכרת (isTopLevel),
 * אחרת השם המקורי כפי שהוא - תיקיות/קבצים שהמשתמש יצר לא מתורגמים. */
fun File.displayName(isTopLevel: Boolean): String {
    if (isTopLevel) ROOT_FOLDER_DISPLAY_NAMES[name]?.let { return it }
    return name
}

/** קובץ שמכיל קוד להרצה - מוצג כטקסט לקריאה בלבד, אף פעם לא מורץ מהקבצים. */
fun isScript(file: File): Boolean = FileRules.isScriptExtension(file.extension)

/**
 * האם [file] בתוך האחסון של המשתמש. תיקיות מערכת (data, system, cache, proc...)
 * ונתוני אפליקציות לא נגישים מהקבצים, גם דרך קישור סמלי שמוביל אליהן.
 */
fun isInsideUserStorage(file: File, root: File): Boolean = try {
    FileRules.isPathInsideUserStorage(file.canonicalPath, root.canonicalPath)
} catch (e: Exception) {
    false
}

fun categorize(file: File): FileCategory = FileRules.categoryOf(file.extension)

/** סדר הרשימה - נבחר בכפתור המיון שבשורה העליונה. תיקיות תמיד לפני קבצים. */
enum class SortOrder(val label: String) { NAME(tr("שם")), DATE(tr("תאריך")), SIZE(tr("גודל")), TYPE(tr("סוג")) }

/** התקדמות של העתקה/העברה ארוכה, וביטול שלה מהמסך. */
class CopyProgress {
    @Volatile var total: Long = 1L
    @Volatile var copied: Long = 0L
    @Volatile var cancelled: Boolean = false
        private set
    val fraction: Float get() = (copied.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f)
    fun cancel() { cancelled = true }
}

/**
 * מצב מפתח (הגדרות > אפשרויות מפתח). בלעדיו הקבצים מציגים רק את מה ששייך
 * למשתמש: בלי תיקיות של אפליקציות (Android, backups, com.xxx) ובלי קבצי
 * מערכת (xml, log, apk). סרטונים תמיד מוצגים.
 */
fun isDeveloperMode(context: android.content.Context): Boolean =
    android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

/** תיקיית מערכת או קובץ טכני (ר' FileRules.isTechnical). תיקיות כמו logs או project.v2 מוצגות. */
private fun isTechnical(entry: File): Boolean = FileRules.isTechnical(entry.name, entry.isDirectory)

/** קישור סמלי - לא נעקב בשום פעולה (מחיקה, העתקה), כדי לא לגעת במקור שלו. */
private fun isLink(file: File): Boolean = NioFiles.isSymbolicLink(file.toPath())

/** עץ הקבצים של [source] בלי לרדת לתוך קישורים סמליים (ואף לא להעתיק אותם). */
private fun ownTree(source: File): Sequence<File> =
    source.walkTopDown()
        .onEnter { it == source || !isLink(it) }
        .filter { it == source || !isLink(it) }

/** מחיקה רקורסיבית שלא עוקבת אחרי קישורים: קישור נמחק כקישור בלבד. */
private fun deleteTree(file: File): Boolean {
    if (!file.exists() && !isLink(file)) return true
    if (isLink(file)) return file.delete()
    if (file.isDirectory) file.listFiles()?.forEach { if (!deleteTree(it)) return false }
    return file.delete()
}

/** גישה אמיתית למערכת הקבצים של המכשיר - בלי נתונים מדומים. */
class FileRepository {

    /** null כשהתיקייה לא נקראת (שגיאת קריאה) - כדי להבדיל ממצב "תיקייה ריקה". */
    fun listDirectory(dir: File, isRoot: Boolean, sort: SortOrder = SortOrder.NAME, developer: Boolean = false, root: File = rootDirectory()): List<FileEntry>? {
        return try {
            val entries = (dir.listFiles() ?: return null)
                .filter { entry ->
                    val name = entry.name
                    if (name.startsWith(".")) return@filter false
                    if (isRoot && name in ROOT_HIDDEN_NAMES) return@filter false
                    if (!developer && isTechnical(entry)) return@filter false
                    // קישור שמוביל אל מחוץ לאחסון (למשל אל /data) לא מוצג בכלל.
                    if (entry.isDirectory && !isInsideUserStorage(entry, root)) return@filter false
                    true
                }
                .map { FileEntry(it, it.isDirectory, if (it.isFile) it.length() else 0L) }
            // זמן השינוי נקרא פעם אחת לכל פריט, לא בכל השוואה של המיון.
            val modified = entries.associate { it.file.path to it.file.lastModified() }
            entries.sortedWith(
                FileSorting.comparator<FileEntry>(
                    EntrySort.valueOf(sort.name),
                    isDirectory = { it.isDirectory },
                    name = { it.file.name },
                    modified = { modified[it.file.path] ?: 0L },
                    size = { it.sizeBytes },
                )
            )
        } catch (e: Exception) {
            null
        }
    }

    fun rootDirectory(): File = android.os.Environment.getExternalStorageDirectory()

    /** מאנדרואיד 11 ומעלה, גישה לכל הקבצים דורשת הרשאת "ניהול כל הקבצים" ייעודית. */
    fun hasAllFilesAccess(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.os.Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun deleteEntry(file: File): Boolean {
        return try {
            deleteTree(file)
        } catch (e: Exception) {
            false
        }
    }

    fun renameEntry(file: File, newName: String): Boolean {
        if (!isValidEntryName(newName)) return false
        // "שמור" בלי שינוי: קודם הקובץ "קיים" והוצגה שגיאה "לא ניתן לשנות את השם".
        if (FileRules.isSameName(file.name, newName)) return true
        return try {
            val target = File(file.parentFile, newName)
            // באחסון שלא מבחין בין אותיות גדולות לקטנות, "a.txt" -> "A.txt" הוא אותו קובץ ולא התנגשות.
            if (target.exists() && !NioFiles.isSameFile(file.toPath(), target.toPath())) false else file.renameTo(target)
        } catch (e: Exception) {
            false
        }
    }

    /** מוודא ששם קובץ/תיקייה חדש לא יכול להזיז את הקובץ לנתיב אחר (לא מכיל
     * מפריד תיקיות) ולא שם רזרבי כמו "." או "..". */
    private fun isValidEntryName(name: String): Boolean = FileRules.isValidEntryName(name)

    /** העתקה עם התקדמות וביטול. ביטול באמצע מוחק את מה שכבר הועתק. */
    fun copyEntry(source: File, destDir: File, progress: CopyProgress = CopyProgress(), targetName: String = source.name): Boolean {
        val target = File(destDir, targetName)
        return try {
            if (target.exists() || target.absolutePath.startsWith(source.absolutePath + File.separator)) return false
            progress.total = ownTree(source).filter { it.isFile }.sumOf { it.length() }.coerceAtLeast(1L)
            ownTree(source).forEach { from ->
                if (progress.cancelled) throw java.util.concurrent.CancellationException()
                val to = File(target, from.relativeTo(source).path)
                if (from.isDirectory) {
                    to.mkdirs()
                } else {
                    to.parentFile?.mkdirs()
                    from.inputStream().use { input ->
                        to.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (progress.cancelled) throw java.util.concurrent.CancellationException()
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                progress.copied += n
                            }
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            target.deleteRecursively()
            false
        }
    }

    fun moveEntry(source: File, destDir: File, progress: CopyProgress = CopyProgress(), targetName: String = source.name): Boolean {
        return try {
            val target = File(destDir, targetName)
            if (target.exists()) return false
            if (source.renameTo(target)) return true
            if (copyEntry(source, destDir, progress, targetName)) { deleteEntry(source); true } else false
        } catch (e: Exception) {
            false
        }
    }

    /** שמירת קובץ טקסט/קוד מהעורך. כתיבה לקובץ זמני ואז החלפה - בלי קובץ חצי-כתוב. */
    /**
     * שמירה אטומית: כותבים לקובץ זמני, מסנכרנים לדיסק, ואז מחליפים את המקור.
     * כשלון בכתיבה או בהחלפה משאיר את הקובץ המקורי בלי שינוי ומוחק את הזמני.
     */
    fun saveText(file: File, text: String): Boolean {
        val tmp = File(file.parentFile, ".${file.name}.saving")
        return try {
            java.io.FileOutputStream(tmp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            try {
                NioFiles.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
                NioFiles.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }

    /** שם פנוי בתיקייה: אם השם תפוס - "שם (2)", "שם (3)"... (לקבצים - לפני הסיומת). */
    fun availableName(destDir: File, name: String, isDirectory: Boolean): String =
        FileRules.availableName(name, isDirectory) { File(destDir, it).exists() }

    fun createFolder(parent: File, name: String): Boolean {
        // אותה בדיקה כמו בשינוי שם - "a/b" יצר קודם שתי תיקיות מקוננות בשקט
        if (!isValidEntryName(name)) return false
        return try {
            val target = File(parent, name)
            if (target.exists()) false else target.mkdirs()
        } catch (e: Exception) {
            false
        }
    }

    fun formatSize(bytes: Long): String = FileRules.formatSize(bytes)

    /**
     * כל הקבצים של המשתמש (בלי תיקיות), לקטגוריות ולקבצים האחרונים במסך הבית.
     * מדלגים על תיקיות מוסתרות, תיקיות מערכת וקישורים, כמו ברשימת התיקייה.
     * כבד - רק מחוץ ל-UI thread.
     */
    fun scanUserFiles(developer: Boolean = false): List<ScannedFile> = scanUserFiles(developer) { true }

    /**
     * כמו [scanUserFiles], ועוצרת מוקדם כש-[keepGoing] מחזיר false (סריקה שבוטלה,
     * למשל כשהמסך התחלף) - כדי ששתי הליכות על כל האחסון לא ירוצו במקביל.
     */
    fun scanUserFiles(developer: Boolean, keepGoing: () -> Boolean): List<ScannedFile> {
        val root = rootDirectory()
        val out = ArrayList<ScannedFile>()
        fun walk(dir: File, depth: Int) {
            if (depth > 12) return
            if (!keepGoing()) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                val name = f.name
                if (name.startsWith(".")) continue
                if (isLink(f)) continue
                if (f.isDirectory) {
                    if (depth == 0 && name in ROOT_HIDDEN_NAMES) continue
                    if (!developer && isTechnical(f)) continue
                    walk(f, depth + 1)
                } else {
                    if (!developer && isTechnical(f)) continue
                    out += ScannedFile(FileEntry(f, false, f.length()), f.lastModified())
                }
            }
        }
        runCatching { walk(root, 0) }
        return out
    }

    /** הקבצים של קטגוריה במסך הבית, ממוינים לפי [sort]. */
    fun categoryEntries(scanned: List<ScannedFile>, category: HomeCategory, sort: SortOrder, rootPath: String = rootDirectory().absolutePath): List<FileEntry> {
        val root = rootPath
        val matching = scanned.filter { category.matches(it.entry.file, root) }
        val collator = java.text.Collator.getInstance(java.util.Locale("he")).apply { strength = java.text.Collator.SECONDARY }
        val sorted = when (sort) {
            SortOrder.NAME -> matching.sortedWith { a, b -> collator.compare(a.entry.file.name, b.entry.file.name) }
            SortOrder.DATE -> matching.sortedByDescending { it.modified }
            SortOrder.SIZE -> matching.sortedByDescending { it.entry.sizeBytes }
            SortOrder.TYPE -> matching.sortedWith(compareBy<ScannedFile> { it.entry.file.extension.lowercase() }.thenByDescending { it.modified })
        }
        return sorted.map { it.entry }
    }

    /** הקבצים שהשתנו לאחרונה - לקטע "אחרונים" במסך הבית. */
    fun recentFiles(scanned: List<ScannedFile>, limit: Int = 4): List<ScannedFile> =
        com.future.files.logic.FileSorting.topByDescending(scanned, limit) { it.modified }

    /** נפח האחסון הפנימי: תפוס ובסך הכול. */
    fun storageUsage(): Pair<Long, Long>? = runCatching {
        val stat = android.os.StatFs(rootDirectory().absolutePath)
        (stat.totalBytes - stat.availableBytes) to stat.totalBytes
    }.getOrNull()
}

/** קובץ מהסריקה, עם זמן השינוי שנקרא פעם אחת (למיון "אחרונים"). */
class ScannedFile(val entry: FileEntry, val modified: Long)

private val DOCUMENT_EXTENSIONS = setOf("pdf", "txt", "md", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "epub")

/** הקטגוריות במסך הבית. */
enum class HomeCategory(val label: String) {
    IMAGES(tr("תמונות")),
    VIDEOS(tr("סרטונים")),
    AUDIO(tr("שמע")),
    DOCUMENTS(tr("מסמכים")),
    DOWNLOADS(tr("הורדות")),
    SCREENSHOTS(tr("צילומי מסך"));

    fun matches(file: File, rootPath: String): Boolean = when (this) {
        IMAGES -> categorize(file) == FileCategory.IMAGE
        VIDEOS -> categorize(file) == FileCategory.VIDEO
        AUDIO -> categorize(file) == FileCategory.AUDIO
        DOCUMENTS -> file.extension.lowercase() in DOCUMENT_EXTENSIONS
        DOWNLOADS -> file.absolutePath.startsWith("$rootPath/Download/") || file.absolutePath.startsWith("$rootPath/Downloads/")
        SCREENSHOTS -> file.parentFile?.name.equals("Screenshots", ignoreCase = true) && categorize(file) == FileCategory.IMAGE
    }
}
