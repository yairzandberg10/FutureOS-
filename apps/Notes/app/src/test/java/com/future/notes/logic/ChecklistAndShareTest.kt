package com.future.notes.logic

import com.future.notes.data.Checklist
import com.future.notes.data.ChecklistItem
import com.future.notes.data.Note
import com.future.notes.data.NoteShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** פורמט הרשימה ששמור ב-content, והשיתוף כטקסט בין שני טלפונים. */
class ChecklistAndShareTest {

    @Test
    fun parseReadsAllMarkerStyles() {
        val items = Checklist.parse("[x] a\n[X] b\n[ ] c\n☑ d\n☐ e\nבלי סימון")
        assertEquals(
            listOf(
                ChecklistItem("a", true), ChecklistItem("b", true), ChecklistItem("c", false),
                ChecklistItem("d", true), ChecklistItem("e", false), ChecklistItem("בלי סימון", false),
            ),
            items,
        )
    }

    @Test
    fun parseSkipsBlankLinesAndHandlesCrLf() {
        assertEquals(
            listOf(ChecklistItem("חלב", true), ChecklistItem("לחם", false)),
            Checklist.parse("[x] חלב\r\n\r\n   \r\n[ ] לחם"),
        )
        assertTrue(Checklist.parse("").isEmpty())
    }

    @Test
    fun serializeParseRoundTrip() {
        val items = listOf(ChecklistItem("חלב", true), ChecklistItem("[x] נראה כמו סימון", false))
        assertEquals(items, Checklist.parse(Checklist.serialize(items)))
    }

    @Test
    fun looksLikeChecklist() {
        assertTrue(Checklist.looksLikeChecklist("☐ a\n☑ b"))
        assertTrue(Checklist.looksLikeChecklist("[ ] a\n\n[X] b"))
        assertFalse(Checklist.looksLikeChecklist("☐ a\nטקסט רגיל"))
        assertFalse(Checklist.looksLikeChecklist(""))
        assertFalse(Checklist.looksLikeChecklist("   \n"))
    }

    @Test
    fun shareRoundTripKeepsTitleAndChecklist() {
        val note = Note(title = "קניות", content = "[x] חלב\n[ ] לחם", isChecklist = true)
        val text = NoteShare.format(note)
        assertEquals("פתק FutureOS: קניות\n☑ חלב\n☐ לחם", text)
        val parsed = NoteShare.parse(text, subject = null)
        assertEquals("קניות", parsed.title)
        assertEquals("[x] חלב\n[ ] לחם", parsed.content)
        assertTrue(parsed.isChecklist)
    }

    @Test
    fun shareOfPlainTextUsesSubjectAsTitle() {
        val parsed = NoteShare.parse("  שלום, מה נשמע?  ", subject = "נושא")
        assertEquals("נושא", parsed.title)
        assertEquals("שלום, מה נשמע?", parsed.content)
        assertFalse(parsed.isChecklist)
    }

    @Test
    fun shareMarkerWithoutBodyGivesEmptyContent() {
        val parsed = NoteShare.parse("פתק FutureOS: רק כותרת", subject = "מתעלמים")
        assertEquals("רק כותרת", parsed.title)
        assertEquals("", parsed.content)
        assertFalse(parsed.isChecklist)
    }
}
