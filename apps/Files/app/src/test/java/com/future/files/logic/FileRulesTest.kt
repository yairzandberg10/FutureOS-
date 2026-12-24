package com.future.files.logic

import com.future.files.data.FileCategory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FileRulesTest {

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
    fun extensionIsAfterLastDot() {
        assertEquals("gz", FileRules.extensionOf("a.tar.gz"))
        assertEquals("", FileRules.extensionOf("README"))
        assertEquals("bashrc", FileRules.extensionOf(".bashrc"))
        assertEquals("", FileRules.extensionOf("שם."))
    }

    @Test
    fun categoryByExtensionIgnoresCase() {
        assertEquals(FileCategory.IMAGE, FileRules.categoryOf("JPG"))
        assertEquals(FileCategory.AUDIO, FileRules.categoryOf("m4a"))
        assertEquals(FileCategory.VIDEO, FileRules.categoryOf("Mp4"))
        assertEquals(FileCategory.PDF, FileRules.categoryOf("pdf"))
        assertEquals(FileCategory.APK, FileRules.categoryOf("APK"))
        assertEquals(FileCategory.TEXT, FileRules.categoryOf("kt"))
        // קובץ בלי סיומת נפתח כטקסט
        assertEquals(FileCategory.TEXT, FileRules.categoryOf(""))
        assertEquals(FileCategory.OTHER, FileRules.categoryOf("docx"))
    }

    @Test
    fun appPackagesAreNeverOpened() {
        for (name in listOf("a.apk", "A.APK", "b.apks", "c.xapk", "d.apkm", "e.apk ")) {
            assertTrue(name, FileRules.isAppPackage(name))
        }
        assertTrue(FileRules.isAppPackage("photo.bin", "application/vnd.android.package-archive"))
        assertFalse(FileRules.isAppPackage("apk"))
        assertFalse(FileRules.isAppPackage("apk.pdf", "application/pdf"))
        assertEquals(FileCategory.APK, FileRules.categoryOf("XAPK"))
    }

    @Test
    fun scriptsAreDetected() {
        assertTrue(FileRules.isScriptExtension("SH"))
        assertTrue(FileRules.isScriptExtension("py"))
        assertFalse(FileRules.isScriptExtension("txt"))
    }

    @Test
    fun technicalFilesAndSystemFolders() {
        assertTrue(FileRules.isTechnical("Android", isDirectory = true))
        assertTrue(FileRules.isTechnical("LOST.DIR", isDirectory = true))
        assertFalse(FileRules.isTechnical("project.v2", isDirectory = true))
        assertTrue(FileRules.isTechnical("data.json", isDirectory = false))
        // תיקייה בשם "cache.xml" היא לא קובץ xml
        assertFalse(FileRules.isTechnical("cache.xml", isDirectory = true))
        assertTrue(FileRules.isTechnical("app.LOG", isDirectory = false))
        assertTrue(FileRules.isTechnical(".nomedia", isDirectory = false))
        assertFalse(FileRules.isTechnical("תמונה.jpg", isDirectory = false))
    }

    @Test
    fun validEntryNames() {
        assertTrue(FileRules.isValidEntryName("מסמך חדש.txt"))
        assertTrue(FileRules.isValidEntryName("...a"))
        assertFalse(FileRules.isValidEntryName(""))
        assertFalse(FileRules.isValidEntryName("   "))
        assertFalse(FileRules.isValidEntryName("."))
        assertFalse(FileRules.isValidEntryName(".."))
        assertFalse(FileRules.isValidEntryName("a/b"))
        assertFalse(FileRules.isValidEntryName("..\\x"))
        assertFalse(FileRules.isValidEntryName("a\u0000b"))
    }

    @Test
    fun sameNameIsCaseSensitive() {
        assertTrue(FileRules.isSameName("a.txt", "a.txt"))
        assertFalse(FileRules.isSameName("a.txt", "A.txt"))
    }

    @Test
    fun availableNameKeepsFreeName() {
        assertEquals("a.txt", FileRules.availableName("a.txt", isDirectory = false) { false })
    }

    @Test
    fun availableNameNumbersBeforeExtension() {
        val taken = setOf("a.txt", "a (2).txt")
        assertEquals("a (3).txt", FileRules.availableName("a.txt", isDirectory = false) { it in taken })
        assertEquals("archive.tar (2).gz", FileRules.availableName("archive.tar.gz", false) { it == "archive.tar.gz" })
    }

    @Test
    fun availableNameForFoldersAndHiddenFiles() {
        // לתיקייה הנקודה היא חלק מהשם
        assertEquals("v1.2 (2)", FileRules.availableName("v1.2", isDirectory = true) { it == "v1.2" })
        assertEquals(".bashrc (2)", FileRules.availableName(".bashrc", isDirectory = false) { it == ".bashrc" })
        assertEquals("תמונות (2)", FileRules.availableName("תמונות", isDirectory = true) { it == "תמונות" })
    }

    @Test
    fun formatSizeUnits() {
        assertEquals("0 B", FileRules.formatSize(0))
        assertEquals("0 B", FileRules.formatSize(-5))
        assertEquals("14 B", FileRules.formatSize(14))
        assertEquals("1023 B", FileRules.formatSize(1023))
        assertEquals("1.0 KB", FileRules.formatSize(1024))
        assertEquals("1.5 KB", FileRules.formatSize(1536))
        assertEquals("1.0 MB", FileRules.formatSize(1024L * 1024))
        assertEquals("2.5 GB", FileRules.formatSize(2_684_354_560L))
    }

    @Test
    fun formatSizeRoundsUpToNextUnit() {
        // קודם: "1024.0 KB" במקום "1.0 MB"
        assertEquals("1.0 MB", FileRules.formatSize(1024L * 1024 - 1))
        assertEquals("1.0 GB", FileRules.formatSize(1024L * 1024 * 1024 - 1))
        assertEquals("1023.9 KB", FileRules.formatSize(1023L * 1024 + 900))
    }

    @Test
    fun formatSizeHugeStaysInGb() {
        assertEquals("2048.0 GB", FileRules.formatSize(2048L * 1024 * 1024 * 1024))
    }

    @Test
    fun pathInsideUserStorage() {
        val root = "/storage/emulated/0"
        assertTrue(FileRules.isPathInsideUserStorage(root, root))
        assertTrue(FileRules.isPathInsideUserStorage("$root/DCIM/Camera", root))
        assertFalse(FileRules.isPathInsideUserStorage("/storage/emulated/01", root))
        assertFalse(FileRules.isPathInsideUserStorage("/data/data", root))
        assertFalse(FileRules.isPathInsideUserStorage("$root/Android/data", root))
        assertFalse(FileRules.isPathInsideUserStorage("$root/Android/data/com.x", root))
        assertFalse(FileRules.isPathInsideUserStorage("$root/Android/obb/com.x", root))
        assertTrue(FileRules.isPathInsideUserStorage("$root/Android/media/com.x", root))
    }

    @Test
    fun pathPrefixIsComparedByWholeFolderNames() {
        // קודם "Android/database" נחסם כאילו הוא "Android/data"
        assertTrue(FileRules.isPathInsideUserStorage("/storage/emulated/0/Android/database", "/storage/emulated/0"))
    }

    @Test
    fun mimeAcceptance() {
        assertTrue(FileRules.mimeAccepted(emptyList(), null))
        assertTrue(FileRules.mimeAccepted(listOf("*/*"), null))
        assertTrue(FileRules.mimeAccepted(listOf("image/*"), "image/png"))
        assertTrue(FileRules.mimeAccepted(listOf("application/pdf"), "application/pdf"))
        assertTrue(FileRules.mimeAccepted(listOf("IMAGE/*"), "image/jpeg"))
        assertFalse(FileRules.mimeAccepted(listOf("image/*"), "video/mp4"))
        assertFalse(FileRules.mimeAccepted(listOf("image/*"), null))
        assertFalse(FileRules.mimeAccepted(listOf("image/*"), "imagex/png"))
    }

    @Test
    fun percentIsClamped() {
        assertEquals(0, FileRules.percent(0f))
        assertEquals(42, FileRules.percent(0.425f))
        assertEquals(100, FileRules.percent(1f))
        assertEquals(100, FileRules.percent(1.7f))
        assertEquals(0, FileRules.percent(-0.2f))
    }
}
