package com.future.files.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class FileSortingTest {

    private data class E(val name: String, val dir: Boolean = false, val modified: Long = 0, val size: Long = 0)

    private fun sorted(sort: EntrySort, vararg items: E): List<String> =
        items.sortedWith(
            FileSorting.comparator<E>(sort, isDirectory = { it.dir }, name = { it.name }, modified = { it.modified }, size = { it.size })
        ).map { it.name }

    @Test
    fun foldersAlwaysFirst() {
        for (sort in EntrySort.values()) {
            val result = sorted(sort, E("a.txt", size = 100, modified = 9), E("zzz", dir = true), E("b.jpg", size = 5, modified = 1))
            assertEquals("sort=$sort", "zzz", result.first())
        }
    }

    @Test
    fun byNameIgnoresCase() {
        assertEquals(listOf("apple", "Banana", "cherry"), sorted(EntrySort.NAME, E("cherry"), E("Banana"), E("apple")))
    }

    @Test
    fun byNameHebrewAlphabet() {
        assertEquals(listOf("אבא", "בית", "תפוח"), sorted(EntrySort.NAME, E("תפוח"), E("אבא"), E("בית")))
    }

    @Test
    fun byDateNewestFirst() {
        assertEquals(
            listOf("new", "mid", "old"),
            sorted(EntrySort.DATE, E("old", modified = 1), E("new", modified = 300), E("mid", modified = 20)),
        )
    }

    @Test
    fun bySizeLargestFirstThenName() {
        assertEquals(
            listOf("big", "a", "b"),
            sorted(EntrySort.SIZE, E("b", size = 10), E("big", size = 1_000), E("a", size = 10)),
        )
    }

    @Test
    fun byTypeCategoryThenExtensionThenName() {
        // TEXT לפני IMAGE (סדר ה-enum), ובתוך IMAGE: jpg לפני png
        assertEquals(
            listOf("notes.txt", "b.jpg", "a.png", "c.png"),
            sorted(EntrySort.TYPE, E("c.png"), E("b.jpg"), E("notes.txt"), E("a.png")),
        )
    }

    @Test
    fun byTypeFoldersSortByNameEvenWithDots() {
        assertEquals(
            listOf("aaa", "com.apkpure.aegon", "x.txt"),
            sorted(EntrySort.TYPE, E("x.txt"), E("com.apkpure.aegon", dir = true), E("aaa", dir = true)),
        )
    }

    @Test
    fun emptyListStaysEmpty() {
        assertEquals(emptyList<String>(), sorted(EntrySort.NAME))
    }

    @Test
    fun topByDescendingMatchesFullSort() {
        val rnd = java.util.Random(42)
        repeat(200) { round ->
            val items = List(rnd.nextInt(40)) { i -> i to rnd.nextInt(10).toLong() } // הרבה שוויונות
            for (limit in listOf(0, 1, 4, 10, 50)) {
                val expected = items.sortedByDescending { it.second }.take(limit)
                assertEquals("round=$round limit=$limit", expected, FileSorting.topByDescending(items, limit) { it.second })
            }
        }
    }

    @Test
    fun scanThrottleOnResume() {
        assertEquals(true, ScanThrottle.shouldRescanOnResume(0L, 1_000L))
        assertEquals(false, ScanThrottle.shouldRescanOnResume(100_000L, 110_000L))
        assertEquals(true, ScanThrottle.shouldRescanOnResume(100_000L, 130_000L))
        // שעון שזז אחורה - סורקים
        assertEquals(true, ScanThrottle.shouldRescanOnResume(100_000L, 50_000L))
    }
}
