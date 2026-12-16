package com.future.recorder.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** שינוי שם של הקלטה על קבצים אמיתיים בתיקייה זמנית (java.io בלבד). */
class RecordingsRenameTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun renameToFreeName() {
        val file = tmp.newFile("הקלטה 1.m4a")
        val renamed = Recordings.rename(file, "  פגישה  ")
        assertEquals("פגישה.m4a", renamed?.name)
        assertTrue(renamed!!.exists())
        assertFalse(file.exists())
    }

    @Test
    fun renameToTakenNameFailsAndKeepsBoth() {
        val a = tmp.newFile("a.m4a")
        val b = tmp.newFile("b.m4a")
        assertNull(Recordings.rename(a, "b"))
        assertTrue(a.exists())
        assertTrue(b.exists())
    }

    @Test
    fun renameToBlankFails() {
        val a = tmp.newFile("a.m4a")
        assertNull(Recordings.rename(a, "   "))
        assertTrue(a.exists())
    }

    @Test
    fun renameWithTypedExtensionDoesNotDoubleIt() {
        val a = tmp.newFile("a.m4a")
        assertEquals("שיחה.m4a", Recordings.rename(a, "שיחה.m4a")?.name)
    }

    @Test
    fun renameWithSlashStaysInSameFolder() {
        val a = tmp.newFile("a.m4a")
        val renamed = Recordings.rename(a, "../x")
        assertEquals(tmp.root, renamed?.parentFile)
        assertEquals(".._x.m4a", renamed?.name)
    }
}
