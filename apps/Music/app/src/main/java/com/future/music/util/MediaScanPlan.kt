package com.future.music.util

/**
 * סריקה אינקרמנטלית של תיקיות השמע: במקום לבקש מ-MediaScanner לסרוק את כל
 * הקבצים בכל חזרה לאפליקציה, סורקים רק קבצים חדשים (נתיב שלא היה בסריקה
 * הקודמת) או שהשתנו מאז שהסריקה הקודמת התחילה. לוגיקה טהורה - נבדקת ב-MediaScanPlanTest.
 */
object MediaScanPlan {

    /** מה שנשמר בין סריקות: מתי התחילה הסריקה הקודמת, ואילו נתיבים היו בה. */
    data class State(val since: Long, val seen: Set<String>)

    /** [files] = (נתיב, lastModified). בלי מצב קודם ([state] null) - הכל נסרק. */
    fun pathsToScan(files: List<Pair<String, Long>>, state: State?): List<String> {
        if (state == null) return files.map { it.first }
        return files.filter { (path, modified) -> path !in state.seen || modified > state.since }.map { it.first }
    }

    /** שורה ראשונה: since. אחריה נתיב בכל שורה. */
    fun encode(state: State): String = buildString {
        append(state.since)
        for (p in state.seen) { append('\n'); append(p) }
    }

    /** null אם הטקסט פגום - ואז סורקים הכל, כמו בפעם הראשונה. */
    fun decode(text: String?): State? {
        if (text.isNullOrEmpty()) return null
        val lines = text.split('\n')
        val since = lines.first().toLongOrNull() ?: return null
        return State(since, lines.drop(1).filter { it.isNotEmpty() }.toHashSet())
    }
}
