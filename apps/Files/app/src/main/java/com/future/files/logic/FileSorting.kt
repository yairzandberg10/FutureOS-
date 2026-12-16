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
}
