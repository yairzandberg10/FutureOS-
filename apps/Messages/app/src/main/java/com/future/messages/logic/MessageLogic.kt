package com.future.messages.logic

import com.future.messages.data.Contact
import com.future.messages.data.Conversation
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * לוגיקה טהורה של ההודעות (בלי android/Compose): זיהוי מספר, חיפוש ברשימות,
 * קיבוץ השיחות ותיקון תאריכים. נבדקת ב-MessageLogicTest.
 */
object MessageLogic {

    private const val HOUR_MS = 3_600_000L

    /** מספר טלפון "סביר" - ספרות, ואולי + בהתחלה ורווחים/מקפים. */
    fun looksLikePhoneNumber(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val digits = trimmed.count { it.isDigit() }
        return digits >= 3 && trimmed.all { it.isDigit() || it in "+-() *#" }
    }

    /** מספר בתוך טקסט RTL: LRI…PDI מבודד אותו כדי ש-"+972…" לא יוצג כ-"972…+". */
    fun isolateLtr(text: String): String = "⁦$text⁩"

    /** שם לתצוגה: שם איש קשר כמו שהוא, ומספר טלפון עטוף ב-LRI…PDI. */
    fun displayName(name: String): String = if (looksLikePhoneNumber(name)) isolateLtr(name.trim()) else name

    /**
     * true אם הספרות [query] מופיעות במספר [stored] - גם כשאחד מקומי (05...)
     * והשני בינלאומי (+9725...). קודם חיפוש "0501234567" לא מצא שיחה
     * שהכתובת שלה +972501234567 (כך מגיעות רוב ההודעות הנכנסות).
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

    /** הרשימה הראשית או הארכיון, מסוננים לפי החיפוש (שם, מספר או תוכן ההודעה האחרונה). */
    fun filterConversations(
        conversations: List<Conversation>,
        archivedThreadIds: Set<Long>,
        showingArchive: Boolean,
        searchText: String,
    ): List<Conversation> {
        val query = searchText.trim()
        return conversations
            .filter { (it.threadId in archivedThreadIds) == showingArchive }
            .filter { c ->
                query.isEmpty() ||
                    c.contact.name.contains(query, ignoreCase = true) ||
                    c.lastMessageText.contains(query, ignoreCase = true) ||
                    numberContains(c.contact.phoneNumber, query)
            }
    }

    /** חיפוש נמענים במסך הודעה קבוצתית - לפי שם או רצף תווים במספר. */
    fun filterGroupContacts(all: List<Contact>, query: String): List<Contact> =
        if (query.isBlank()) all
        else all.filter { it.name.contains(query, ignoreCase = true) || it.phoneNumber.contains(query) }

    /**
     * תאריך של הודעה נכנסת שנשמרה "בעתיד" (שעון מרכזייה שזז בשעות שלמות):
     * מורידים את מספר השעות השלמות, מעוגל למעלה, שבהן היא בעתיד.
     */
    fun correctedFutureDate(date: Long, now: Long): Long {
        if (date <= now) return date
        val hours = (date - now + HOUR_MS - 1) / HOUR_MS
        return date - hours * HOUR_MS
    }

    /** שעה ברשימת השיחות: "HH:mm" להיום, "dd.MM" לימים אחרים, וריק בלי תאריך. */
    fun formatListTime(
        timestamp: Long,
        now: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (timestamp <= 0L) return ""
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = now }
        val then = Calendar.getInstance(timeZone).apply { timeInMillis = timestamp }
        val sameDay = nowCal.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) &&
            nowCal.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        val format = SimpleDateFormat(if (sameDay) "HH:mm" else "dd.MM", locale)
        format.timeZone = timeZone
        return format.format(Date(timestamp))
    }
}

/**
 * מקבץ שורות SMS (ממוינות מהחדש לישן) לשיחות: ההודעה הראשונה של כל
 * thread_id היא האחרונה בו, ונספרות כל ההודעות שלא נקראו.
 */
class ConversationAggregator {
    private class Acc(var address: String? = null, var lastText: String = "", var lastDate: Long = 0L, var unread: Int = 0)

    private val byThread = LinkedHashMap<Long, Acc>()

    fun add(threadId: Long, address: String, body: String?, date: Long, isRead: Boolean) {
        val acc = byThread.getOrPut(threadId) { Acc() }
        if (acc.address == null) {
            acc.address = address
            acc.lastText = body ?: ""
            acc.lastDate = date
        }
        if (!isRead) acc.unread++
    }

    /** השיחות, מהחדשה לישנה. [resolve] ממיר כתובת לאיש קשר. */
    fun conversations(resolve: (String) -> Contact): List<Conversation> =
        byThread.entries
            .mapNotNull { (threadId, acc) ->
                val address = acc.address ?: return@mapNotNull null
                Conversation(
                    threadId = threadId,
                    contact = resolve(address),
                    lastMessageText = acc.lastText,
                    lastMessageTimestamp = acc.lastDate,
                    unreadCount = acc.unread,
                )
            }
            .sortedByDescending { it.lastMessageTimestamp }
}
