package com.future.messages.logic

import com.future.messages.data.Contact
import com.future.messages.data.Conversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class MessageLogicTest {

    private val hour = 3_600_000L

    private fun conv(id: Long, name: String, number: String, text: String = "", ts: Long = 0L, unread: Int = 0) =
        Conversation(id, Contact(name, number), text, ts, unread)

    private val mom = conv(1, "אמא", "+972501234567", "מה שלומך?")
    private val bank = conv(2, "+972527654321", "+972527654321", "Your code is 1234")
    private val work = conv(3, "Office", "036001234", "פגישה מחר")
    private val list = listOf(mom, bank, work)

    @Test fun looksLikePhoneNumber() {
        assertTrue(MessageLogic.looksLikePhoneNumber(" +972-50-123 4567 "))
        assertTrue(MessageLogic.looksLikePhoneNumber("*2700#"))
        assertFalse(MessageLogic.looksLikePhoneNumber("12"))
        assertFalse(MessageLogic.looksLikePhoneNumber("אמא 050"))
        assertFalse(MessageLogic.looksLikePhoneNumber("   "))
    }

    @Test fun displayNameIsolatesNumbersOnly() {
        assertEquals("⁦+972501234567⁩", MessageLogic.displayName(" +972501234567 "))
        assertEquals("אמא", MessageLogic.displayName("אמא"))
    }

    @Test fun numberContainsLocalAgainstInternational() {
        // הבאג שתוקן: חיפוש מקומי לא מצא שיחה שכתובתה +972
        assertTrue(MessageLogic.numberContains("+972501234567", "050-1234567"))
        assertTrue(MessageLogic.numberContains("0501234567", "+972 50 123"))
        assertFalse(MessageLogic.numberContains("036001234", "05"))
        assertFalse(MessageLogic.numberContains("0501234567", "abc"))
    }

    @Test fun filterConversationsByNameTextAndNumber() {
        assertEquals(list, MessageLogic.filterConversations(list, emptySet(), false, "  "))
        assertEquals(listOf(mom), MessageLogic.filterConversations(list, emptySet(), false, "אמא"))
        assertEquals(listOf(work), MessageLogic.filterConversations(list, emptySet(), false, "פגישה"))
        assertEquals(listOf(bank), MessageLogic.filterConversations(list, emptySet(), false, "YOUR CODE"))
        assertEquals(listOf(mom), MessageLogic.filterConversations(list, emptySet(), false, "0501234567"))
    }

    @Test fun filterConversationsSeparatesArchive() {
        val archived = setOf(2L)
        assertEquals(listOf(mom, work), MessageLogic.filterConversations(list, archived, false, ""))
        assertEquals(listOf(bank), MessageLogic.filterConversations(list, archived, true, ""))
        assertTrue(MessageLogic.filterConversations(list, archived, true, "אמא").isEmpty())
    }

    @Test fun filterGroupContacts() {
        val all = listOf(Contact("Dana", "0501111111"), Contact("דני", "0522222222"))
        assertEquals(all, MessageLogic.filterGroupContacts(all, " "))
        assertEquals(listOf(all[0]), MessageLogic.filterGroupContacts(all, "dan"))
        assertEquals(listOf(all[1]), MessageLogic.filterGroupContacts(all, "052"))
    }

    @Test fun correctedFutureDateRemovesWholeHours() {
        val now = 1_000_000_000_000L
        // שעון מרכזייה שזז שעתיים קדימה, הודעה שהגיעה לפני 5 דקות
        val received = now - 5 * 60_000L
        assertEquals(received, MessageLogic.correctedFutureDate(received + 2 * hour, now))
        assertEquals(now - 1, MessageLogic.correctedFutureDate(now - 1, now))
        assertEquals(now, MessageLogic.correctedFutureDate(now, now))
        assertTrue(MessageLogic.correctedFutureDate(now + 30 * hour + 1, now) <= now)
    }

    @Test fun outgoingMessageIsStaleOnlyAfterAWhile() {
        val now = 1_000_000_000_000L
        // נשלחה לפני 5 דקות - עוד יכולה לקבל תוצאה; לפני שעה - כבר לא
        assertTrue(now - 5 * 60_000L > MessageLogic.staleOutgoingBefore(now))
        assertTrue(now - hour < MessageLogic.staleOutgoingBefore(now))
    }

    @Test fun formatListTimeTodayVsOtherDays() {
        val tz = TimeZone.getTimeZone("Asia/Jerusalem")
        val cal = Calendar.getInstance(tz).apply { clear(); set(2026, Calendar.DECEMBER, 16, 14, 30) }
        val now = cal.timeInMillis
        assertEquals("09:05", MessageLogic.formatListTime(now - (5 * hour + 25 * 60_000L), now, Locale.US, tz))
        assertEquals("15.12", MessageLogic.formatListTime(now - 24 * hour, now, Locale.US, tz))
        // אותו יום בשנה אחרת אינו "היום"
        assertEquals("16.12", MessageLogic.formatListTime(now - 365L * 24 * hour, now, Locale.US, tz))
        assertEquals("", MessageLogic.formatListTime(0L, now, Locale.US, tz))
    }

    @Test fun aggregatorKeepsNewestPerThreadAndCountsUnread() {
        val agg = ConversationAggregator()
        // מהחדש לישן, כמו ב-DATE DESC
        agg.add(7, "+972501234567", "חדש", 300, isRead = false)
        agg.add(9, "036001234", null, 200, isRead = true)
        agg.add(7, "+972501234567", "ישן", 100, isRead = false)
        agg.add(7, "+972501234567", "עוד יותר ישן", 50, isRead = true)
        val result = agg.conversations { Contact(if (it.startsWith("+")) "אמא" else it, it) }
        assertEquals(listOf(7L, 9L), result.map { it.threadId })
        assertEquals("חדש", result[0].lastMessageText)
        assertEquals(300L, result[0].lastMessageTimestamp)
        assertEquals(2, result[0].unreadCount)
        assertEquals("אמא", result[0].contact.name)
        assertEquals("", result[1].lastMessageText)
        assertEquals(0, result[1].unreadCount)
    }

    @Test fun aggregatorSortsByNewestEvenIfInputUnsorted() {
        val agg = ConversationAggregator()
        agg.add(1, "a", "x", 10, true)
        agg.add(2, "b", "y", 20, true)
        assertEquals(listOf(2L, 1L), agg.conversations { Contact(it, it) }.map { it.threadId })
        assertTrue(ConversationAggregator().conversations { Contact(it, it) }.isEmpty())
    }

    @Test fun mmsUpdatesPreviewAndAddsMmsOnlyThreads() {
        val agg = ConversationAggregator()
        agg.add(1, "a", null, 100, true, id = 11)
        agg.add(2, "b", null, 300, false, id = 22)
        assertTrue(agg.needsAddress(3))
        agg.addMms(1, null, "תמונה", 200)
        agg.addMms(2, null, "ישן", 250)
        agg.addMms(3, "c", "רק תמונה", 400)
        assertEquals(listOf(22L), agg.lastMessageIds())
        agg.fillBodies(mapOf(22L to "sms"))
        val result = agg.conversations { Contact(it, it) }
        assertEquals(listOf(3L, 2L, 1L), result.map { it.threadId })
        assertEquals(listOf("רק תמונה", "sms", "תמונה"), result.map { it.lastMessageText })
        assertEquals(listOf(0, 1, 0), result.map { it.unreadCount })
    }

    /** סריקה בלי BODY + מילוי גוף לפי _id נותנת בדיוק את מה שסריקה עם BODY נותנת. */
    @Test fun aggregatorTwoPassMatchesSinglePass() {
        data class Row(val id: Long, val thread: Long, val address: String, val body: String?, val date: Long, val read: Boolean)
        val rows = listOf( // DATE DESC
            Row(40, 7, "+972501234567", "חדש", 300, false),
            Row(12, 9, "036001234", null, 250, true),
            Row(41, 7, "+972501234567", "ישן", 200, false),
            Row(5, 3, "*019", "טיוטה", 150, true),
            Row(3, 9, "036001234", "קודם", 100, false),
            Row(1, 7, "+972501234567", "עוד יותר ישן", 50, true),
        )
        val single = ConversationAggregator()
        rows.forEach { single.add(it.thread, it.address, it.body, it.date, it.read) }
        val twoPass = ConversationAggregator()
        rows.forEach { twoPass.add(it.thread, it.address, null, it.date, it.read, it.id) }
        assertEquals(listOf(40L, 12L, 5L), twoPass.lastMessageIds())
        val bodies = rows.associate { it.id to it.body }.filterKeys { it in twoPass.lastMessageIds() }
        twoPass.fillBodies(bodies)
        val resolve: (String) -> Contact = { Contact(it, it) }
        assertEquals(single.conversations(resolve), twoPass.conversations(resolve))
    }

    @Test fun aggregatorChunksAndPlaceholders() {
        val ids = (1L..1201L).toList()
        val chunks = ConversationAggregator.chunkIds(ids)
        assertEquals(listOf(500, 500, 201), chunks.map { it.size })
        assertEquals(ids, chunks.flatten())
        assertEquals("?,?,?", ConversationAggregator.placeholders(3))
        assertEquals("?", ConversationAggregator.placeholders(1))
    }
}
