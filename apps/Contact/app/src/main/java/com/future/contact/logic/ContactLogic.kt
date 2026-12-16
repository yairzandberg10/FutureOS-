package com.future.contact.logic

import com.future.contact.data.Contact
import com.future.contact.data.ContactSort
import com.future.contact.util.T9Search
import java.text.Collator
import java.util.Locale

/**
 * לוגיקה טהורה של אנשי הקשר (בלי android/Compose): מיון, סינון וחיפוש,
 * ובדיקת מספר. נבדקת ב-ContactLogicTest.
 */
object ContactLogic {

    /** תווים שמותרים במספר טלפון שנשמר או שמגיע מ-intent. */
    private const val PHONE_CHARS = "+*#,;() -"

    /**
     * סדר האותיות: שמות בעברית קודם, אחריהם שמות באותיות לועזיות, ובסוף
     * כל השאר (ספרות, סימנים). בתוך כל קבוצה - סדר מילוני של השפה.
     */
    fun sortContacts(list: List<Contact>, sort: ContactSort): List<Contact> {
        val collator = Collator.getInstance(Locale.forLanguageTag("he")).apply { strength = Collator.PRIMARY }
        if (sort == ContactSort.RECENT) return list.sortedByDescending { it.updatedAt }
        if (sort == ContactSort.FAVORITES) {
            return list.sortedWith(
                compareByDescending<Contact> { it.isFavorite }
                    .thenBy { scriptBucket(it.name) }
                    .thenComparator { a, b -> collator.compare(a.name, b.name) }
            )
        }
        val key: (Contact) -> String = {
            if (sort == ContactSort.LAST_NAME) it.alternativeName.ifBlank { it.name } else it.name
        }
        return list.sortedWith(
            compareBy<Contact> { scriptBucket(key(it)) }.thenComparator { a, b -> collator.compare(key(a), key(b)) }
        )
    }

    /** 0 עברית, 1 לטינית, 2 אותיות אחרות, 3 ספרות/סימנים/ריק. */
    fun scriptBucket(name: String): Int {
        val first = name.trim().firstOrNull() ?: return 3
        return when {
            first in '֐'..'׿' -> 0
            first.isLetter() && first.code < 0x0250 -> 1
            first.isLetter() -> 2
            else -> 3
        }
    }

    /** אנשי הקשר של לשונית: במועדפים - מועדפים שאינם חסומים, אחרת כולם. */
    fun contactsInTab(contacts: List<Contact>, favoritesOnly: Boolean): List<Contact> =
        if (favoritesOnly) contacts.filter { it.isFavorite && !it.isBlocked } else contacts

    /**
     * true אם הספרות [query] מופיעות במספר [stored] - גם כשאחד מקומי (05...)
     * והשני בינלאומי (+9725...). קודם חיפוש "0501234567" לא מצא איש קשר
     * ששמור כ-"+972 50-123-4567".
     */
    fun numberContains(stored: String, query: String): Boolean {
        val q = query.filter(Char::isDigit)
        if (q.isEmpty()) return false
        val digits = stored.filter(Char::isDigit)
        if (digits.contains(q)) return true
        val alternate = when {
            q.startsWith("00") -> null
            q.startsWith("0") && q.length > 1 -> "972" + q.drop(1)
            q.startsWith("972") && q.length > 3 -> "0" + q.drop(3)
            else -> null
        } ?: return false
        return digits.contains(alternate)
    }

    /** הרשימה המוצגת: טקסט חופשי (שם או מספר) ו/או T9 מהספרות (שם או מספר). */
    fun filterContacts(contacts: List<Contact>, searchText: String, t9Query: String): List<Contact> {
        val text = searchText.trim()
        return contacts.filter { c ->
            (text.isEmpty() || c.name.contains(text, ignoreCase = true) || c.phoneNumbers.any { numberContains(it, text) }) &&
                (t9Query.isEmpty() || T9Search.matchesAnyWord(c.name, t9Query) || c.phoneNumbers.any { numberContains(it, t9Query) })
        }
    }

    /** מספר טלפון תקין לשמירה: תווי חיוג בלבד ולפחות 3 ספרות ("abc" נדחה). */
    fun isValidPhone(number: String): Boolean =
        number.all { it.isDigit() || it in PHONE_CHARS } && number.count { it.isDigit() } >= 3

    /** מספר מ-ACTION_INSERT (חשוף לכל אפליקציה): רק תווי מספר טלפון, עד 64 תווים. */
    fun sanitizeInsertNumber(raw: String?): String =
        raw.orEmpty().filter { c -> c.isDigit() || c in PHONE_CHARS }.take(64)

    /** אחרי מחיקה הפוקוס עובר לשורה שאחרי, ואם היא אחרונה - לזו שלפניה. null אם לא נמצא. */
    fun neighborAfterRemoval(list: List<Contact>, removedId: String): String? {
        val at = list.indexOfFirst { it.id == removedId }
        if (at < 0) return null
        return (list.getOrNull(at + 1) ?: list.getOrNull(at - 1))?.id
    }
}
