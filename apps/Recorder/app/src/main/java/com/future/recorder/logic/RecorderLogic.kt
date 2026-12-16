package com.future.recorder.logic

/**
 * לוגיקה טהורה של הרשמקול (בלי Compose ובלי android.*): שמות קבצים, זמנים
 * ומצב הנגן. Recordings, PlayerScreen ו-RecorderHomeScreen קוראים לכאן.
 */
object RecorderLogic {
    const val BASE_NAME = "הקלטה"
    const val EXTENSION = "m4a"

    /** מהירויות ההשמעה, לפי סדר המחזור של # (1× ← 1.25× ← 1.5× ← 2× ← 0.75×). */
    val PLAYBACK_SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

    /** mm:ss, או h:mm:ss מעל שעה. זמן שלילי מוצג כ-00:00. */
    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    /** שם מבודד לתצוגה (FSI...PDI), כך ששם שמערבב אנגלית ועברית לא מתהפך. */
    fun isolated(name: String): String = "${Char(0x2068)}$name${Char(0x2069)}"

    /**
     * המספר הפנוי הבא ל"הקלטה N", לפי שמות הקבצים (בלי סיומת) שכבר בתיקייה.
     * רק שמות בתבנית "הקלטה N" תופסים מספר.
     */
    fun nextRecordingNumber(existingNamesWithoutExtension: Iterable<String>): Int {
        val used = existingNamesWithoutExtension.mapNotNull {
            if (it.startsWith("$BASE_NAME ")) it.removePrefix("$BASE_NAME ").toIntOrNull() else null
        }.toSet()
        var n = 1
        while (n in used) n++
        return n
    }

    fun recordingFileName(number: Int): String = "$BASE_NAME $number.$EXTENSION"

    /**
     * שם חדש שהמשתמש הקליד ← שם קובץ (בלי סיומת), או null אם לא נשאר שם.
     * תווים אסורים במערכת קבצים הופכים ל-_, ו-".m4a" שהוקלד בסוף לא מוכפל.
     */
    fun sanitizeRecordingName(input: String): String? {
        var clean = input.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.endsWith(".$EXTENSION", ignoreCase = true)) clean = clean.dropLast(EXTENSION.length + 1).trimEnd()
        return clean.ifEmpty { null }
    }

    /** הקלטה נשמרת אם העצירה הצליחה, או אם הוקלטה לפחות [minKeptMs] גם כשהעצירה נכשלה. */
    fun shouldKeepRecording(stopSucceeded: Boolean, elapsedMs: Long, minKeptMs: Long): Boolean =
        stopSucceeded || elapsedMs >= minKeptMs

    // ---- נגן ----

    /**
     * המיקום אחרי דילוג. אורך לא ידוע (MediaPlayer מחזיר -1) לא מפיל את האפליקציה:
     * קודם coerceIn(0, -1) זרק IllegalArgumentException על חץ ימינה/שמאלה.
     */
    fun seekTarget(currentMs: Int, deltaMs: Int, durationMs: Int): Int {
        val target = currentMs.toLong() + deltaMs
        return target.coerceIn(0L, durationMs.coerceAtLeast(0).toLong()).toInt()
    }

    /** OK אחרי שההקלטה הסתיימה (או כמעט) מתחיל מההתחלה. */
    fun shouldRestartFromBeginning(positionMs: Int, durationMs: Int): Boolean = positionMs >= durationMs - 50

    /** החלק שהושמע, 0..1, לסרגל ההתקדמות. */
    fun progressFraction(positionMs: Int, durationMs: Int): Float =
        if (durationMs > 0) (positionMs / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    /** המהירות הבאה במחזור; מהירות לא מוכרת חוזרת לראשונה (1×). */
    fun nextSpeed(current: Float): Float =
        PLAYBACK_SPEEDS[(PLAYBACK_SPEEDS.indexOf(current) + 1) % PLAYBACK_SPEEDS.size]

    /** "1.5×" - LRI…PDI כדי שבשורה עברית הסימן יישאר אחרי המספר. */
    fun speedLabel(speed: Float): String =
        "⁦" + (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')) + "×⁩"
}
