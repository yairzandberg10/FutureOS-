package com.future.files.logic

import com.future.files.data.FileCategory

/**
 * כללים טהורים של הקבצים (בלי Compose ובלי android.*): שמות, גודל, סוג וקבצים
 * טכניים. FileRepository, MainActivity והמסכים קוראים לכאן.
 */
object FileRules {

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "json", "xml", "csv", "log", "kt", "kts", "java", "py", "js", "ts",
        "html", "htm", "css", "yml", "yaml", "ini", "conf", "cfg", "sh", "c", "cpp", "h",
        "hpp", "gradle", "properties", "toml", "sql", "gitignore", "env"
    )
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp")
    private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "opus")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "3gp", "avi", "mov", "m4v")
    private val SCRIPT_EXTENSIONS = setOf("sh", "bash", "py", "bat", "cmd", "ps1", "js", "rb", "pl")

    /** קבצי התקנה של אפליקציות, כולל חבילות מפוצלות. לא נפתחים בשום דרך. */
    private val APP_PACKAGE_EXTENSIONS = setOf("apk", "apks", "xapk", "apkm")

    /** תיקיות מערכת - מוסתרות תמיד כשמצב מפתח כבוי. */
    private val SYSTEM_FOLDERS = setOf(
        "android", "lost.dir", "backups", "backup", "bugreports", "mtklog", "debuglogger", "data", "obb", "system", "cache", "temp", "tmp",
    )

    /** סיומות של קבצים טכניים - מוסתרות כשמצב מפתח כבוי. */
    private val TECHNICAL_EXTENSIONS = setOf(
        "xml", "log", "apk", "apks", "xapk", "apkm", "dex", "so", "bin", "db", "db-journal", "tmp", "ini", "cfg", "conf",
        "prop", "dat", "lock", "bak", "json", "nomedia",
    )

    /** הסיומת כמו File.extension: מה שאחרי הנקודה האחרונה, או "" בלי נקודה. */
    fun extensionOf(name: String): String = name.substringAfterLast('.', "")

    fun categoryOf(extension: String): FileCategory {
        val ext = extension.lowercase()
        return when {
            ext in APP_PACKAGE_EXTENSIONS -> FileCategory.APK
            ext == "pdf" -> FileCategory.PDF
            ext in IMAGE_EXTENSIONS -> FileCategory.IMAGE
            ext in AUDIO_EXTENSIONS -> FileCategory.AUDIO
            ext in VIDEO_EXTENSIONS -> FileCategory.VIDEO
            ext in TEXT_EXTENSIONS || ext.isEmpty() -> FileCategory.TEXT
            else -> FileCategory.OTHER
        }
    }

    /**
     * האם אסור להעביר את הקובץ לאפליקציה אחרת: קובץ התקנה, לפי הסיומת או לפי סוג ה-MIME
     * (קובץ ששמו שונה). בלי זה "פתח באפליקציה חיצונית" פתח את מתקין החבילות.
     */
    fun isAppPackage(name: String, mime: String? = null): Boolean =
        categoryOf(extensionOf(name.trim())) == FileCategory.APK ||
            mime?.lowercase() == "application/vnd.android.package-archive"

    fun isScriptExtension(extension: String): Boolean = extension.lowercase() in SCRIPT_EXTENSIONS

    /** תיקיית מערכת או קובץ טכני - מוסתרים כשמצב מפתח כבוי. */
    fun isTechnical(name: String, isDirectory: Boolean): Boolean =
        if (isDirectory) name.lowercase() in SYSTEM_FOLDERS
        else extensionOf(name).lowercase() in TECHNICAL_EXTENSIONS

    /**
     * שם חדש לקובץ/תיקייה לא יכול להזיז אותו לנתיב אחר (מפריד תיקיות),
     * ולא להיות שם רזרבי כמו "." או "..". תו NUL אסור בכל מערכת קבצים.
     */
    fun isValidEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name == "." || name == "..") return false
        if (name.contains("/") || name.contains("\\")) return false
        if (name.contains('\u0000')) return false
        return true
    }

    /** "שמור" בלי לשנות את השם - אין מה לעשות, וזו לא שגיאה. */
    fun isSameName(currentName: String, newName: String): Boolean = currentName == newName

    /**
     * שם פנוי בתיקייה: אם השם תפוס - "שם (2)", "שם (3)"... (לקבצים - לפני הסיומת;
     * קובץ מוסתר כמו ".bashrc" נחשב כולו לשם).
     */
    fun availableName(name: String, isDirectory: Boolean, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = if (isDirectory) -1 else name.lastIndexOf('.').takeIf { it > 0 } ?: -1
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (exists("$base ($n)$ext")) n++
        return "$base ($n)$ext"
    }

    /**
     * גודל קריא: "14 B", "1.5 KB", "2.0 MB"... ערך שהעיגול שלו מגיע ל-1024
     * עולה ליחידה הבאה (1048575 בתים הם "1.0 MB" ולא "1024.0 KB").
     */
    fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024 && unitIndex < units.size - 1) {
            value /= 1024
            unitIndex++
        }
        if (unitIndex > 0 && value >= 1023.95 && unitIndex < units.size - 1) {
            value /= 1024
            unitIndex++
        }
        // בייטים שלמים בלי ".0" (14 B, לא 14.0 B).
        return if (unitIndex == 0) "%d B".format(bytes) else "%.1f %s".format(value, units[unitIndex])
    }

    /**
     * האם נתיב (קנוני) נמצא בתוך האחסון של המשתמש, ולא בנתוני אפליקציות
     * (Android/data, Android/obb). ההשוואה לפי רכיבי נתיב שלמים: "/root2" אינו
     * בתוך "/root", ו-"Android/database" אינו "Android/data".
     */
    fun isPathInsideUserStorage(path: String, rootPath: String): Boolean {
        fun isUnder(p: String, dir: String) = p == dir || p.startsWith("$dir/")
        return isUnder(path, rootPath) &&
            !isUnder(path, "$rootPath/Android/data") && !isUnder(path, "$rootPath/Android/obb")
    }

    // האם קובץ מסוג mime מתאים לבקשת בחירה עם patterns (למשל image/ וכוכבית).
    // בלי סוגים, או עם תבנית "הכל", כל קובץ מתאים. ההשוואה לא תלויה באותיות גדולות.
    fun mimeAccepted(patterns: List<String>, mime: String?): Boolean {
        if (patterns.isEmpty() || patterns.any { it == "*/*" || it == "*" }) return true
        val m = mime?.lowercase() ?: return false
        return patterns.any { raw ->
            val pattern = raw.lowercase()
            pattern == m || (pattern.endsWith("/*") && m.startsWith(pattern.removeSuffix("*")))
        }
    }

    /** אחוז שלם להצגת התקדמות העתקה ("מעתיק · 42%"). */
    fun percent(fraction: Float): Int = (fraction.coerceIn(0f, 1f) * 100).toInt()
}
