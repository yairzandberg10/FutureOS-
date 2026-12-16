package com.future.dialer.logic

import com.future.dialer.data.model.CallRecord
import com.future.dialer.data.model.CallStats
import com.future.dialer.data.model.CallType
import com.future.dialer.data.model.Contact
import com.future.dialer.util.T9Search

/**
 * לוגיקה טהורה של החייגן (בלי android/Compose) - השוואת מספרים, הצעות
 * חיוג, חיפוש ויומן. נבדקת ב-PhoneMatchingTest.
 */
object PhoneMatching {

    /** ספרות ASCII בלבד: Char.isDigit() מקבל גם ספרות ערביות-הודיות ופרסיות (DL-22). */
    fun digitsOf(number: String): String = number.filter { it in '0'..'9' }

    /** מפתח השוואה: תשע הספרות האחרונות (052... מול +97252...), או null בלי ספרות. */
    fun matchKey(number: String): String? {
        val digits = digitsOf(number)
        if (digits.isEmpty()) return null
        return if (digits.length > 9) digits.takeLast(9) else digits
    }

    /** ספרות בלבד, בלי קידומת 972 או 0 מובילה - כדי ש-052 ימצא +972 52. */
    fun numberKey(number: String): String {
        val digits = digitsOf(number)
        val key = when {
            digits.startsWith("972") -> digits.drop(3)
            digits.startsWith("0") -> digits.drop(1)
            else -> digits
        }
        return key.ifEmpty { digits }
    }

    /**
     * true אם הספרות שהוקלדו [typedDigits] מופיעות במספר השמור [stored] - גם
     * כשאחד מהם בפורמט מקומי (05...) והשני בינלאומי (+9725...). קודם הייתה
     * רק השוואה ישירה, ולכן "0501234567" לא מצא איש קשר ששמור כ-+972501234567.
     */
    fun numberContains(stored: String, typedDigits: String): Boolean {
        val clean = digitsOf(typedDigits)
        if (clean.isEmpty()) return false
        val storedDigits = digitsOf(stored)
        if (storedDigits.contains(clean)) return true
        val alternate = when {
            clean.startsWith("00") -> null
            clean.startsWith("0") && clean.length > 1 -> "972" + clean.drop(1)
            clean.startsWith("972") && clean.length > 3 -> "0" + clean.drop(3)
            else -> null
        } ?: return false
        return storedDigits.contains(alternate)
    }

    /** אנשי קשר שמתאימים למה שהוקלד במקלדת (ספרות במספר או T9 בשם) - עד [limit]. */
    fun dialSuggestions(digits: String, contacts: List<Contact>, limit: Int = 6): List<Contact> {
        // בלי ספרות ("**") אין מה להתאים - contains("") היה מחזיר כל איש קשר.
        if (digits.length < 2 || digitsOf(digits).isEmpty()) return emptyList()
        return contacts.filter { numberContains(it.phoneNumber, digits) || T9Search.matchesAnyWord(it.name, digits) }
            .take(limit)
    }

    /** איש הקשר של המספר המוקלד: משלוש ספרות, קודם לפי מספר ואז T9 על השם. */
    fun dialMatch(digits: String, contacts: List<Contact>): Contact? {
        if (digits.length < 3 || digitsOf(digits).isEmpty()) return null
        return contacts.firstOrNull { numberContains(it.phoneNumber, digits) }
            ?: contacts.firstOrNull { T9Search.matchesAnyWord(it.name, digits) }
    }

    /** הסינון של מסך החיפוש: ספרות - T9 בשם או מספר בלי קידומת; אחרת - טקסט בשם או במספר. */
    fun filterContacts(contacts: List<Contact>, rawQuery: String): List<Contact> {
        val raw = rawQuery.trim()
        val query = raw.lowercase()
        if (query.isEmpty()) return contacts
        return if (raw.all { it in '0'..'9' }) {
            val key = numberKey(raw)
            contacts.filter { contact ->
                T9Search.matchesAnyWord(contact.name, raw) ||
                    contact.allNumbers.any { numberKey(it).contains(key) }
            }
        } else {
            contacts.filter { it.name.lowercase().contains(query) || it.phoneNumber.contains(query) }
        }
    }

    /** איש הקשר של מספר, לפי matchKey על כל המספרים שלו. */
    fun contactFor(number: String, contacts: List<Contact>): Contact? {
        val key = matchKey(number) ?: return null
        return contacts.firstOrNull { c -> c.allNumbers.any { matchKey(it) == key } }
    }

    /** השיחות האחרונות עם מספר - עד [limit]. */
    fun historyFor(number: String, calls: List<CallRecord>, limit: Int = 30): List<CallRecord> {
        val key = matchKey(number) ?: return emptyList()
        return calls.filter { matchKey(it.phoneNumber) == key }.take(limit)
    }

    /** סיכום הדקות של היומן ("סטטיסטיקות"). */
    fun statsOf(calls: List<CallRecord>): CallStats = CallStats(
        incomingSeconds = calls.filter { it.type == CallType.INCOMING }.sumOf { it.duration },
        outgoingSeconds = calls.filter { it.type == CallType.OUTGOING }.sumOf { it.duration },
        incomingCount = calls.count { it.type == CallType.INCOMING && it.duration > 0 },
        outgoingCount = calls.count { it.type == CallType.OUTGOING },
        missedCount = calls.count { it.type == CallType.MISSED },
    )

    /** מספר מ-intent של DIAL/tel: - רק תווי חיוג ובאורך סביר, או null. */
    fun sanitizeDialString(raw: String?, maxLength: Int): String? =
        raw?.filter { it in '0'..'9' || it in "+*#,;" }
            ?.take(maxLength)
            ?.takeIf { it.isNotEmpty() }

    /** "4:12", ומשעה ומעלה "1:02:03". */
    fun duration(seconds: Long): String =
        if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
        else "%d:%02d".format(seconds / 60, seconds % 60)

    /** מספר טלפון בתוך טקסט RTL: LRI…PDI מבודד אותו כדי ש-"+972…" לא יוצג הפוך. */
    fun isolate(number: String): String = "⁦$number⁩"

    /** שם לתצוגה: שם איש קשר כמו שהוא, ומספר (כשאין שם) עטוף בבידוד. */
    fun displayName(name: String): String =
        if (name.any { it in '0'..'9' } && name.all { it in '0'..'9' || it in "+-() *#,;" }) isolate(name) else name
}
