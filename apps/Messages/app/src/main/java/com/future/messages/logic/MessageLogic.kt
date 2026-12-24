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
    private const val STALE_OUTGOING_MS = 15 * 60_000L

    /** הודעה יוצאת שעדיין "שולח..." ונוצרה לפני הזמן הזה כבר לא תקבל תוצאה. */
    fun staleOutgoingBefore(now: Long): Long = now - STALE_OUTGOING_MS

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
    private class Acc(
        var address: String? = null,
        var lastText: String = "",
        var lastDate: Long = 0L,
        var unread: Int = 0,
        var lastId: Long = NO_ID,
    )

    private val byThread = LinkedHashMap<Long, Acc>()

    fun add(threadId: Long, address: String, body: String?, date: Long, isRead: Boolean) =
        add(threadId, address, body, date, isRead, NO_ID)

    /**
     * כמו [add], עם ה-_id של השורה. כך אפשר לסרוק את כל הטבלה בלי BODY (העמודה
     * הכבדה), ואחר כך לשלוף את הגוף רק להודעה האחרונה של כל שיחה ([lastMessageIds]
     * ו-[fillBodies]). התוצאה זהה לסריקה עם BODY.
     */
    fun add(threadId: Long, address: String, body: String?, date: Long, isRead: Boolean, id: Long) {
        val acc = byThread.getOrPut(threadId) { Acc() }
        if (acc.address == null) {
            acc.address = address
            acc.lastText = body ?: ""
            acc.lastDate = date
            acc.lastId = id
        }
        if (!isRead) acc.unread++
    }

    /** true אם MMS מהתאריך הזה חדש ממה שיש בשיחה, או שאין בה SMS בכלל. */
    fun isNewer(threadId: Long, date: Long): Boolean = byThread[threadId].let { it?.address == null || date > it.lastDate }

    /** שיחה שיש בה רק MMS - צריך להביא לה גם כתובת. */
    fun needsAddress(threadId: Long): Boolean = byThread[threadId]?.address == null

    /**
     * MMS שחדש מה-SMS האחרון הופך להודעה האחרונה. [address] נחוץ רק לשיחה בלי SMS.
     * לא נספר כלא-נקרא: סימון שיחה כנקראה מעדכן רק SMS.
     */
    fun addMms(threadId: Long, address: String?, text: String, date: Long) {
        if (!isNewer(threadId, date)) return
        val acc = byThread.getOrPut(threadId) { Acc() }
        acc.address = acc.address ?: address ?: return
        acc.lastText = text
        acc.lastDate = date
        acc.lastId = NO_ID
    }

    /** ה-_id של ההודעה האחרונה בכל שיחה (רק לשורות שנוספו עם id). */
    fun lastMessageIds(): List<Long> =
        byThread.values.mapNotNull { acc -> acc.lastId.takeIf { acc.address != null && it != NO_ID } }

    /** ממלא את טקסט ההודעה האחרונה מתוך מפה _id → BODY (גוף null הופך ל-""). */
    fun fillBodies(bodies: Map<Long, String?>) {
        for (acc in byThread.values) {
            if (acc.lastId != NO_ID && bodies.containsKey(acc.lastId)) acc.lastText = bodies[acc.lastId] ?: ""
        }
    }

    companion object {
        private const val NO_ID = Long.MIN_VALUE

        /** מחלק רשימת מזהים לנתחים, כדי לא לעבור את מגבלת הפרמטרים של SQLite (999). */
        fun chunkIds(ids: List<Long>, size: Int = 500): List<List<Long>> = ids.chunked(size)

        /** "?,?,?" באורך [n] - ל-selection של `_id IN (...)`. */
        fun placeholders(n: Int): String = List(n) { "?" }.joinToString(",")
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
