package com.future.files.logic

import java.text.Collator
import java.util.Locale

/** סדר המיון בלוגיקה - אותם ערכים כמו data.SortOrder, בלי התוויות המתורגמות. */
enum class EntrySort { NAME, DATE, SIZE, TYPE }

/** מיון רשימת התיקייה, בלי android.* - הנתונים מגיעים דרך פונקציות בחירה. */
object FileSorting {

    /**
     * סדר אלפביתי אמיתי (עברית): עברית לחוד ואנגלית לחוד, כל אחת לפי הא"ב שלה,
     * בלי תלות באותיות גדולות.
     */
    fun nameCollator(): Collator =
        Collator.getInstance(Locale("he")).apply { strength = Collator.SECONDARY }

    /**
     * תיקיות תמיד לפני קבצים, ובתוך כל קבוצה לפי [sort]:
     * שם; תאריך (החדש ראשון); גודל (הגדול ראשון, ואז שם); סוג - קטגוריה, סיומת ושם.
     * לתיקיות אין סיומת ("com.apkpure.aegon" לא נחשב סיומת "aegon").
     */
    fun <T> comparator(
        sort: EntrySort,
        isDirectory: (T) -> Boolean,
        name: (T) -> String,
        modified: (T) -> Long,
        size: (T) -> Long,
    ): Comparator<T> {
        val collator = nameCollator()
        val byName = Comparator<T> { a, b -> collator.compare(name(a), name(b)) }
        val bySort: Comparator<T> = when (sort) {
            EntrySort.NAME -> byName
            EntrySort.DATE -> compareByDescending<T> { modified(it) }
            EntrySort.SIZE -> compareByDescending<T> { size(it) }.then(byName)
            EntrySort.TYPE -> compareBy<T> { if (isDirectory(it)) 0 else FileRules.categoryOf(FileRules.extensionOf(name(it))).ordinal }
                .thenBy { if (isDirectory(it)) "" else FileRules.extensionOf(name(it)).lowercase() }
                .then(byName)
        }
        return compareByDescending<T> { isDirectory(it) }.then(bySort)
    }

    /**
     * [limit] הפריטים עם [key] הגבוה ביותר, מהגבוה לנמוך - בדיוק כמו
     * `sortedByDescending(key).take(limit)` (כולל סדר יציב בשוויון), אבל במעבר
     * אחד בלי למיין את כל הרשימה. לסריקת "אחרונים" עם אלפי קבצים.
     */
    fun <T> topByDescending(items: List<T>, limit: Int, key: (T) -> Long): List<T> {
        if (limit <= 0) return emptyList()
        val top = ArrayList<T>(limit + 1)
        val keys = ArrayList<Long>(limit + 1)
        for (item in items) {
            val k = key(item)
            if (top.size == limit && k <= keys[limit - 1]) continue
            // אחרי כל הפריטים עם מפתח >= k, כדי לשמור על סדר יציב.
            var pos = top.size
            while (pos > 0 && keys[pos - 1] < k) pos--
            top.add(pos, item)
            keys.add(pos, k)
            if (top.size > limit) {
                top.removeAt(limit)
                keys.removeAt(limit)
            }
        }
        return top
    }
}

/**
 * מתי לסרוק שוב את האחסון כשחוזרים לאפליקציה: לא אם הסריקה הקודמת חדשה
 * מ-[minIntervalMs]. סריקה שנגרמה משינוי אחר (מעבר למסך הבית, מצב מפתח) לא עוברת כאן.
 */
object ScanThrottle {
    const val RESUME_MIN_INTERVAL_MS = 30_000L

    fun shouldRescanOnResume(lastScanAt: Long, now: Long, minIntervalMs: Long = RESUME_MIN_INTERVAL_MS): Boolean =
        lastScanAt <= 0L || now - lastScanAt >= minIntervalMs || now < lastScanAt
}
