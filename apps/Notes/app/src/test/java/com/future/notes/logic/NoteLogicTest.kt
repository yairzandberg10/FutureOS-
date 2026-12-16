package com.future.notes.logic

import com.future.notes.data.ChecklistItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class NoteLogicTest {

    private lateinit var savedLocale: Locale

    @Before
    fun setUp() {
        savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(savedLocale)
    }

    @Test
    fun emptyNoteNeedsNoTitleNoContentNoAudio() {
        assertTrue(NoteLogic.isEmpty("", "", null))
        assertTrue(NoteLogic.isEmpty("   ", "\n\t", null))
        assertFalse(NoteLogic.isEmpty("קניות", "", null))
        assertFalse(NoteLogic.isEmpty("", "חלב", null))
        // הקלטה בלבד היא פתק שלם
        assertFalse(NoteLogic.isEmpty("", "", "/data/audio/note_1.m4a"))
    }

    @Test
    fun previewOfTextNoteIsContentAsIs() {
        assertEquals("שורה 1\nשורה 2", NoteLogic.preview("שורה 1\nשורה 2", isChecklist = false))
    }

    @Test
    fun previewOfChecklistShowsBoxes() {
        assertEquals("☑ חלב\n☐ לחם", NoteLogic.preview("[x] חלב\n[ ] לחם", isChecklist = true))
    }

    @Test
    fun textToChecklistSkipsBlankLinesAndTrims() {
        assertEquals("[ ] חלב\n[ ] לחם", NoteLogic.textToChecklist("  חלב \n\n   \nלחם"))
    }

    @Test
    fun textToChecklistOfEmptyTextIsEmpty() {
        assertEquals("", NoteLogic.textToChecklist(""))
    }

    @Test
    fun checklistToTextDropsMarks() {
        assertEquals("חלב\nלחם", NoteLogic.checklistToText("[x] חלב\n[ ] לחם"))
    }

    @Test
    fun textChecklistRoundTripKeepsItems() {
        val text = "ביצים\nקמח\nsugar"
        assertEquals(text, NoteLogic.checklistToText(NoteLogic.textToChecklist(text)))
    }

    @Test
    fun toggleItemFlipsOnlyThatIndex() {
        val items = listOf(ChecklistItem("a", false), ChecklistItem("b", true))
        assertEquals(listOf(ChecklistItem("a", true), ChecklistItem("b", true)), NoteLogic.toggleItem(items, 0))
        assertEquals(listOf(ChecklistItem("a", false), ChecklistItem("b", false)), NoteLogic.toggleItem(items, 1))
        // אינדקס מחוץ לטווח לא משנה כלום
        assertEquals(items, NoteLogic.toggleItem(items, 5))
    }

    @Test
    fun removeAndRenameItem() {
        val items = listOf(ChecklistItem("a", false), ChecklistItem("b", true), ChecklistItem("c", false))
        assertEquals(listOf(ChecklistItem("a", false), ChecklistItem("c", false)), NoteLogic.removeItem(items, 1))
        assertEquals(ChecklistItem("בננה", true), NoteLogic.renameItem(items, 1, "  בננה  ")[1])
    }

    @Test
    fun addItemIgnoresBlankAndTrims() {
        val items = listOf(ChecklistItem("a", true))
        assertNull(NoteLogic.addItem(items, "   "))
        assertEquals(listOf(ChecklistItem("a", true), ChecklistItem("חדש", false)), NoteLogic.addItem(items, " חדש "))
    }

    @Test
    fun formatDurationMinutesAndSeconds() {
        assertEquals("0:00", NoteLogic.formatDuration(0))
        assertEquals("0:00", NoteLogic.formatDuration(999))
        assertEquals("0:59", NoteLogic.formatDuration(59_999))
        assertEquals("1:00", NoteLogic.formatDuration(60_000))
        assertEquals("61:01", NoteLogic.formatDuration(3_661_000))
    }

    @Test
    fun formatDurationNegativeIsZero() {
        // קודם: -1500ms הוצג "0:-1"
        assertEquals("0:00", NoteLogic.formatDuration(-1_500))
    }

    @Test
    fun escapeLikeEscapesWildcards() {
        assertEquals("50\\%", NoteLogic.escapeLike("50%"))
        assertEquals("a\\_b", NoteLogic.escapeLike("a_b"))
        assertEquals("c:\\\\x", NoteLogic.escapeLike("c:\\x"))
        assertEquals("שלום עולם", NoteLogic.escapeLike("שלום עולם"))
        assertEquals("", NoteLogic.escapeLike(""))
    }
}
