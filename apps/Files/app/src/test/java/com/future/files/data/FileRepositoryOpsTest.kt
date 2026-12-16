package com.future.files.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** שינוי שם, תיקייה חדשה, העתקה ומחיקה על קבצים אמיתיים בתיקייה זמנית (java.io בלבד). */
class FileRepositoryOpsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val repo = FileRepository()

    @Test
    fun renameToFreeName() {
        val f = tmp.newFile("a.txt")
        assertTrue(repo.renameEntry(f, "ב.txt"))
        assertFalse(f.exists())
        assertTrue(File(tmp.root, "ב.txt").exists())
    }

    @Test
    fun renameToSameNameIsNotAnError() {
        // קודם: "שמור" בלי שינוי החזיר false והוצגה שגיאה
        val f = tmp.newFile("a.txt")
        assertTrue(repo.renameEntry(f, "a.txt"))
        assertTrue(f.exists())
    }

    @Test
    fun renameToExistingOrInvalidNameFails() {
        val a = tmp.newFile("a.txt")
        tmp.newFile("b.txt")
        assertFalse(repo.renameEntry(a, "b.txt"))
        assertFalse(repo.renameEntry(a, "../a.txt"))
        assertFalse(repo.renameEntry(a, ".."))
        assertFalse(repo.renameEntry(a, "  "))
        assertTrue(a.exists())
    }

    @Test
    fun createFolderRefusesNestedPathsAndDuplicates() {
        assertTrue(repo.createFolder(tmp.root, "תיקייה"))
        assertTrue(File(tmp.root, "תיקייה").isDirectory)
        assertFalse(repo.createFolder(tmp.root, "תיקייה"))
        assertFalse(repo.createFolder(tmp.root, "a/b"))
        assertFalse(File(tmp.root, "a").exists())
    }

    @Test
    fun availableNameOnDisk() {
        tmp.newFile("photo.jpg")
        tmp.newFile("photo (2).jpg")
        assertEquals("photo (3).jpg", repo.availableName(tmp.root, "photo.jpg", isDirectory = false))
        assertEquals("other.jpg", repo.availableName(tmp.root, "other.jpg", isDirectory = false))
    }

    @Test
    fun copyFolderWithContentAndProgress() {
        val src = tmp.newFolder("src")
        File(src, "sub").mkdirs()
        File(src, "a.txt").writeText("שלום")
        File(src, "sub/b.txt").writeText("12345")
        val dest = tmp.newFolder("dest")
        val progress = CopyProgress()
        assertTrue(repo.copyEntry(src, dest, progress))
        assertEquals("שלום", File(dest, "src/a.txt").readText())
        assertEquals("12345", File(dest, "src/sub/b.txt").readText())
        assertEquals(1f, progress.fraction, 0.0001f)
        assertTrue(File(src, "a.txt").exists())
    }

    @Test
    fun copyIntoItselfOrOverExistingFails() {
        val src = tmp.newFolder("src")
        File(src, "a.txt").writeText("x")
        assertFalse(repo.copyEntry(src, src))
        assertFalse(File(src, "src").exists())
        val dest = tmp.newFolder("dest")
        File(dest, "src").mkdirs()
        assertFalse(repo.copyEntry(src, dest))
    }

    @Test
    fun cancelledCopyLeavesNothingBehind() {
        val src = tmp.newFolder("src")
        File(src, "a.txt").writeText("x")
        val dest = tmp.newFolder("dest")
        val progress = CopyProgress().apply { cancel() }
        assertFalse(repo.copyEntry(src, dest, progress))
        assertFalse(File(dest, "src").exists())
    }

    @Test
    fun moveWithTargetName() {
        val f = tmp.newFile("a.txt")
        f.writeText("x")
        val dest = tmp.newFolder("dest")
        assertTrue(repo.moveEntry(f, dest, targetName = "a (2).txt"))
        assertFalse(f.exists())
        assertEquals("x", File(dest, "a (2).txt").readText())
    }

    @Test
    fun deleteFolderRecursively() {
        val dir = tmp.newFolder("d")
        File(dir, "x/y").mkdirs()
        File(dir, "x/y/z.txt").writeText("z")
        assertTrue(repo.deleteEntry(dir))
        assertFalse(dir.exists())
        // מחיקה של מה שכבר לא קיים היא הצלחה
        assertTrue(repo.deleteEntry(dir))
    }

    @Test
    fun saveTextReplacesAtomically() {
        val f = tmp.newFile("note.txt")
        f.writeText("ישן")
        assertTrue(repo.saveText(f, "חדש"))
        assertEquals("חדש", f.readText())
        assertFalse(File(tmp.root, ".note.txt.saving").exists())
    }

    @Test
    fun copyProgressFractionIsClamped() {
        val p = CopyProgress()
        p.total = 0
        p.copied = 10
        assertEquals(1f, p.fraction, 0f)
        p.total = 100
        p.copied = 25
        assertEquals(0.25f, p.fraction, 0.0001f)
    }
}
