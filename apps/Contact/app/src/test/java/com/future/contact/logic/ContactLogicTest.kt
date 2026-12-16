package com.future.contact.logic

import com.future.contact.data.Contact
import com.future.contact.data.ContactSort
import com.future.contact.util.T9Search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactLogicTest {

    private fun c(
        id: String,
        name: String,
        vararg numbers: String,
        fav: Boolean = false,
        blocked: Boolean = false,
        alt: String = "",
        updated: Long = 0L,
    ) = Contact(
        id = id, name = name, phoneNumbers = numbers.toList(), photoUri = null,
        isFavorite = fav, alternativeName = alt, isBlocked = blocked, updatedAt = updated,
    )

    private val avi = c("1", "אבי לוי", "+972 50-123-4567", fav = true, alt = "לוי, אבי", updated = 10)
    private val zeev = c("2", "זאב כהן", "052-7654321", alt = "כהן, זאב", updated = 30)
    private val dana = c("3", "Dana", "03-1234567", fav = true, blocked = true, updated = 20)
    private val star = c("4", "*מוקד", "*2700")
    private val all = listOf(star, dana, zeev, avi)

    @Test fun scriptBucketOrder() {
        assertEquals(0, ContactLogic.scriptBucket("  אבי"))
        assertEquals(1, ContactLogic.scriptBucket("Dana"))
        assertEquals(2, ContactLogic.scriptBucket("Борис"))
        assertEquals(3, ContactLogic.scriptBucket("123"))
        assertEquals(3, ContactLogic.scriptBucket(""))
    }

    @Test fun firstNameSortPutsHebrewThenLatinThenSymbols() {
        val ids = ContactLogic.sortContacts(all, ContactSort.FIRST_NAME).map { it.id }
        assertEquals(listOf("1", "2", "3", "4"), ids)
    }

    @Test fun lastNameSortUsesAlternativeName() {
        // כהן לפני לוי; לדנה אין שם חלופי ולכן נשאר השם הרגיל
        val ids = ContactLogic.sortContacts(all, ContactSort.LAST_NAME).map { it.id }
        assertEquals(listOf("2", "1", "3", "4"), ids)
    }

    @Test fun recentSortIsNewestFirst() {
        val ids = ContactLogic.sortContacts(all, ContactSort.RECENT).map { it.id }
        assertEquals(listOf("2", "3", "1", "4"), ids)
    }

    @Test fun favoritesSortPutsFavoritesFirst() {
        val ids = ContactLogic.sortContacts(all, ContactSort.FAVORITES).map { it.id }
        assertEquals(listOf("1", "3", "2", "4"), ids)
    }

    @Test fun sortOfEmptyListIsEmpty() {
        assertTrue(ContactLogic.sortContacts(emptyList(), ContactSort.FIRST_NAME).isEmpty())
    }

    @Test fun favoritesTabHidesBlocked() {
        assertEquals(listOf(avi), ContactLogic.contactsInTab(all, favoritesOnly = true))
        assertEquals(all, ContactLogic.contactsInTab(all, favoritesOnly = false))
    }

    @Test fun numberContainsAcrossLocalAndInternational() {
        // הבאג שתוקן: "050..." לא מצא מספר ששמור כ-+972
        assertTrue(ContactLogic.numberContains("+972 50-123-4567", "0501234567"))
        assertTrue(ContactLogic.numberContains("050-1234567", "972501234567"))
        assertTrue(ContactLogic.numberContains("050-1234567", "4567"))
        assertFalse(ContactLogic.numberContains("03-1234567", "05"))
        assertFalse(ContactLogic.numberContains("050-1234567", "אבי"))
    }

    @Test fun filterByTextNameOrNumber() {
        assertEquals(all, ContactLogic.filterContacts(all, "  ", ""))
        assertEquals(listOf(zeev), ContactLogic.filterContacts(all, "כהן", ""))
        assertEquals(listOf(dana), ContactLogic.filterContacts(all, "dAnA", ""))
        assertEquals(listOf(avi), ContactLogic.filterContacts(all, "050-1234567", ""))
    }

    @Test fun filterByT9QueryOnLastNameAndNumber() {
        // כ=5 ה=2 ן=4: "524" תואם את "כהן" (שם המשפחה, מילה שנייה)
        assertTrue(T9Search.matchesAnyWord("זאב כהן", "524"))
        assertEquals(listOf(zeev), ContactLogic.filterContacts(all, "", "524"))
        // "52" תואם גם את "לוי" (ל=5 ו=2), לפי סדר הרשימה
        assertEquals(listOf(zeev, avi), ContactLogic.filterContacts(all, "", "52"))
        // T9 על ספרות מקומיות מוצא מספר בינלאומי
        assertEquals(listOf(avi), ContactLogic.filterContacts(all, "", "0501"))
    }

    @Test fun textAndT9MustBothMatch() {
        assertTrue(ContactLogic.filterContacts(all, "Dana", "52").isEmpty())
    }

    @Test fun phoneValidation() {
        assertTrue(ContactLogic.isValidPhone("050-123 4567"))
        assertTrue(ContactLogic.isValidPhone("+972 (50) 1234567"))
        assertTrue(ContactLogic.isValidPhone("*2700"))
        assertFalse(ContactLogic.isValidPhone("*31#"))
        assertFalse(ContactLogic.isValidPhone("12"))
        assertFalse(ContactLogic.isValidPhone("abc123"))
        assertFalse(ContactLogic.isValidPhone(""))
    }

    @Test fun insertNumberIsSanitizedAndCapped() {
        assertEquals("+972-50-1234567", ContactLogic.sanitizeInsertNumber("+972-50-1234567<script>"))
        assertEquals("", ContactLogic.sanitizeInsertNumber(null))
        assertEquals(64, ContactLogic.sanitizeInsertNumber("1".repeat(100)).length)
    }

    @Test fun neighborAfterRemoval() {
        val list = listOf(avi, zeev, dana)
        assertEquals("2", ContactLogic.neighborAfterRemoval(list, "1"))
        assertEquals("2", ContactLogic.neighborAfterRemoval(list, "3"))
        assertNull(ContactLogic.neighborAfterRemoval(listOf(avi), "1"))
        assertNull(ContactLogic.neighborAfterRemoval(list, "missing"))
    }
}
