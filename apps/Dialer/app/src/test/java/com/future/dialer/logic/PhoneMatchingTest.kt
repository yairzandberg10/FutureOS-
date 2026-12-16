package com.future.dialer.logic

import com.future.dialer.data.model.CallRecord
import com.future.dialer.data.model.CallType
import com.future.dialer.data.model.Contact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneMatchingTest {

    private val yossi = Contact(id = "1", name = "יוסי כהן", phoneNumber = "+972501234567")
    private val dana = Contact(id = "2", name = "Dana Levi", phoneNumber = "052-765-4321")
    private val multi = Contact(
        id = "3", name = "משה", phoneNumber = "0731112222",
        allNumbers = listOf("0731112222", "+972 54 999 8888"),
    )
    private val all = listOf(yossi, dana, multi)

    private fun call(number: String, type: CallType, duration: Long = 0L, ts: Long = 0L) =
        CallRecord(id = number + ts, name = null, phoneNumber = number, timestamp = ts, duration = duration, type = type)

    @Test fun digitsOfKeepsOnlyAsciiDigits() {
        assertEquals("972501234567", PhoneMatching.digitsOf("+972-50-123 4567"))
        // ספרות ערביות-הודיות לא נחשבות ספרות חיוג
        assertEquals("", PhoneMatching.digitsOf("١٢٣"))
    }

    @Test fun matchKeyUsesLastNineDigits() {
        assertEquals("501234567", PhoneMatching.matchKey("+972501234567"))
        assertEquals("501234567", PhoneMatching.matchKey("050-1234567"))
        assertEquals("1234", PhoneMatching.matchKey("1234"))
        assertNull(PhoneMatching.matchKey(""))
        assertNull(PhoneMatching.matchKey("*#"))
    }

    @Test fun numberKeyDropsIsraeliPrefixes() {
        assertEquals("521234567", PhoneMatching.numberKey("+972 52 1234567"))
        assertEquals("521234567", PhoneMatching.numberKey("052-1234567"))
        assertEquals("0", PhoneMatching.numberKey("0"))
        assertEquals("", PhoneMatching.numberKey(""))
    }

    @Test fun numberContainsLocalAgainstInternational() {
        // הבאג שתוקן: מספר מקומי מלא לא מצא מספר ששמור בפורמט +972
        assertTrue(PhoneMatching.numberContains("+972501234567", "0501234567"))
        assertTrue(PhoneMatching.numberContains("0501234567", "972501234567"))
        assertTrue(PhoneMatching.numberContains("+972501234567", "4567"))
        assertFalse(PhoneMatching.numberContains("0731234567", "05"))
        assertFalse(PhoneMatching.numberContains("0501234567", "**"))
        assertFalse(PhoneMatching.numberContains("0501234567", ""))
    }

    @Test fun dialSuggestionsNeedTwoCharsAndDigits() {
        assertTrue(PhoneMatching.dialSuggestions("5", all).isEmpty())
        assertTrue(PhoneMatching.dialSuggestions("**", all).isEmpty())
        assertEquals(listOf(yossi), PhoneMatching.dialSuggestions("0501", all))
    }

    @Test fun dialSuggestionsByHebrewT9OnLastName() {
        // כ=5 ה=2 -> "52" תואם את "כהן"; וגם המספר של דנה מכיל 52
        val result = PhoneMatching.dialSuggestions("52", all)
        assertTrue(yossi in result)
        assertTrue(dana in result)
    }

    @Test fun dialSuggestionsAreCapped() {
        val many = (1..10).map { Contact(id = "$it", name = "x", phoneNumber = "05000000$it") }
        assertEquals(6, PhoneMatching.dialSuggestions("0500", many).size)
    }

    @Test fun dialMatchPrefersNumberOverName() {
        assertNull(PhoneMatching.dialMatch("05", all))
        assertEquals(yossi, PhoneMatching.dialMatch("0501234567", all))
        assertEquals(dana, PhoneMatching.dialMatch("0527654321", all))
        // "326" = Dan(a) ב-T9 אנגלי
        assertEquals(dana, PhoneMatching.dialMatch("326", all))
    }

    @Test fun filterContactsByDigitsTextAndEmpty() {
        assertEquals(all, PhoneMatching.filterContacts(all, "   "))
        assertEquals(listOf(dana), PhoneMatching.filterContacts(all, "levi"))
        // מספר שני של משה, בפורמט מקומי מול +972
        assertEquals(listOf(multi), PhoneMatching.filterContacts(all, "0549998888"))
    }

    @Test fun contactForMatchesAnyOfTheNumbers() {
        assertEquals(multi, PhoneMatching.contactFor("054-999-8888", all))
        assertEquals(yossi, PhoneMatching.contactFor("0501234567", all))
        assertNull(PhoneMatching.contactFor("", all))
        assertNull(PhoneMatching.contactFor("0599999999", all))
    }

    @Test fun historyForFiltersAndLimits() {
        val calls = (1..5).map { call("+972501234567", CallType.INCOMING, ts = it.toLong()) } +
            call("0527654321", CallType.OUTGOING)
        assertEquals(5, PhoneMatching.historyFor("0501234567", calls).size)
        assertEquals(2, PhoneMatching.historyFor("0501234567", calls, limit = 2).size)
        assertTrue(PhoneMatching.historyFor("", calls).isEmpty())
    }

    @Test fun statsCountsByType() {
        val calls = listOf(
            call("1", CallType.INCOMING, 60),
            call("2", CallType.INCOMING, 0),
            call("3", CallType.OUTGOING, 30),
            call("4", CallType.OUTGOING, 0),
            call("5", CallType.MISSED),
            call("6", CallType.VOICEMAIL, 20),
        )
        val s = PhoneMatching.statsOf(calls)
        assertEquals(60L, s.incomingSeconds)
        assertEquals(30L, s.outgoingSeconds)
        assertEquals(1, s.incomingCount)
        assertEquals(2, s.outgoingCount)
        assertEquals(1, s.missedCount)
        assertEquals(90L, s.totalSeconds)
    }

    @Test fun sanitizeDialStringKeepsOnlyDialChars() {
        assertEquals("+972501234567", PhoneMatching.sanitizeDialString("+972-50-123-4567", 32))
        assertEquals("*31#", PhoneMatching.sanitizeDialString("*31#abc", 32))
        assertEquals("1234", PhoneMatching.sanitizeDialString("123456", 4))
        assertNull(PhoneMatching.sanitizeDialString("hello", 32))
        assertNull(PhoneMatching.sanitizeDialString(null, 32))
    }

    @Test fun durationFormatsMinutesAndHours() {
        assertEquals("0:00", PhoneMatching.duration(0))
        assertEquals("4:12", PhoneMatching.duration(252))
        assertEquals("59:59", PhoneMatching.duration(3599))
        assertEquals("1:02:03", PhoneMatching.duration(3723))
    }

    @Test fun displayNameIsolatesOnlyNumbers() {
        assertEquals("⁦+972 50-123⁩", PhoneMatching.displayName("+972 50-123"))
        assertEquals("יוסי", PhoneMatching.displayName("יוסי"))
        assertEquals("Room 101", PhoneMatching.displayName("Room 101"))
        assertEquals("*#", PhoneMatching.displayName("*#"))
    }
}
