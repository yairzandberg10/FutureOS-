package com.future.futureui.controlcenter.logic

/**
 * קריאה של כמה מפתחות Settings מוסתרים בסשן root אחד, במקום תהליך `su` נפרד
 * לכל מפתח (GridControlManager.refresh רץ כל 2 שניות כשמרכז הבקרה פתוח).
 *
 * הפקודה מדפיסה שורה אחת לכל מפתח: `<MARK>ns/key=<value>`. החלק הזה טהור
 * (בלי אנדרואיד) כדי שאפשר לבדוק אותו ב-JUnit.
 */
object SettingsBatch {

    private const val MARK = "__FUI__"
    private val SAFE = Regex("^[A-Za-z0-9_.]{1,128}$")

    /** מזהה המפתח במפה שמחזירה [parse]. */
    fun id(ns: String, key: String): String = "$ns/$key"

    /**
     * פקודת shell אחת שקוראת את כל [keys] (זוגות של namespace ומפתח). מפתח עם
     * תווים לא צפויים לא נכנס לפקודה בכלל - כל המפתחות כאן הם קבועים בקוד, אבל
     * עדיף לא לשרשר לפקודת root משהו שלא נבדק.
     */
    fun command(keys: List<Pair<String, String>>, withScreenRecord: Boolean = false): String? {
        val safe = keys.distinct().filter { (ns, key) -> ns in NAMESPACES && SAFE.matches(key) }
        val parts = safe.map { (ns, key) -> "echo \"$MARK${id(ns, key)}=\$(settings get $ns $key)\"" } +
            // האם הקלטת מסך רצה (pidof) - באותו סשן, במקום su נוסף
            (if (withScreenRecord) listOf("echo \"$MARK$SCREEN_RECORD=\$(pidof screenrecord)\"") else emptyList())
        if (parts.isEmpty()) return null
        return parts.joinToString("; ")
    }

    /** המפתח במפה של [parse] לתוצאת pidof screenrecord (null = לא רצה). */
    const val SCREEN_RECORD = "pidof/screenrecord"

    /**
     * מפרק את הפלט של [command]. ערך ריק או "null" (המפתח לא קיים) - null, כמו
     * הקריאה הבודדת. מפתח שאין לו שורה בכלל (su נכשל) - לא נמצא במפה.
     */
    fun parse(output: String): Map<String, String?> {
        val out = HashMap<String, String?>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith(MARK)) continue
            val body = line.removePrefix(MARK)
            val eq = body.indexOf('=')
            if (eq <= 0) continue
            val value = body.substring(eq + 1).trim()
            out[body.substring(0, eq)] = value.takeIf { it.isNotEmpty() && it != "null" }
        }
        return out
    }

    private val NAMESPACES = setOf("system", "secure", "global")
}
