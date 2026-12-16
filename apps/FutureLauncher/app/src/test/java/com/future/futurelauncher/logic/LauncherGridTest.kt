package com.future.futurelauncher.logic

import com.future.futurelauncher.ui.LauncherItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** רשת 4x4: אינדקס = שורה * 4 + עמודה. פריט 1x1 בבדיקות = תיקייה (בלי ResolveInfo). */
class LauncherGridTest {

    private fun folder(id: String) = LauncherItem.Folder(id = id, label = id)
    private fun widget(id: String, sx: Int, sy: Int) = LauncherItem.Widget(id = id, widgetId = -1, spanX = sx, spanY = sy)

    private fun page(vararg placed: Pair<Int, LauncherItem>): MutableList<LauncherItem> {
        val p = LauncherGrid.emptyPage().toMutableList()
        placed.forEach { (i, item) -> p[i] = item }
        LauncherGrid.recalculateOccupiedSlots(p)
        return p
    }

    private fun occupant(items: List<LauncherItem>, i: Int): String? = (items[i] as LauncherItem.Empty).isOccupiedBy

    @Test fun paginatePadsEveryPageTo16() {
        val pages = LauncherGrid.paginate((1..17).map { folder("f$it") })
        assertEquals(2, pages.size)
        assertEquals(16, pages[1].size)
        assertEquals("f17", pages[1][0].id)
        assertTrue(pages[1].drop(1).all { it is LauncherItem.Empty })
        assertTrue(LauncherGrid.paginate(emptyList()).isEmpty())
    }

    @Test fun cellsForUsesTargetThenClassicFormula() {
        assertEquals(3, LauncherGrid.cellsFor(3, 0f, 4))
        assertEquals(2, LauncherGrid.cellsFor(0, 110f, 4))
        assertEquals(4, LauncherGrid.cellsFor(0, 400f, 4))
        assertEquals(1, LauncherGrid.cellsFor(0, 0f, 4))
        assertEquals(4, LauncherGrid.cellsFor(9, 0f, 4))
    }

    @Test fun recalculateMarksAndClearsWidgetCells() {
        val p = page(0 to widget("w", 2, 2))
        assertEquals("w", occupant(p, 1))
        assertEquals("w", occupant(p, 4))
        assertEquals("w", occupant(p, 5))
        assertNull(occupant(p, 2))
        // הווידג'ט הוסר - הסימונים הישנים ("רפאים") נמחקים
        p[0] = LauncherItem.Empty()
        LauncherGrid.recalculateOccupiedSlots(p)
        assertNull(occupant(p, 1))
        assertNull(occupant(p, 5))
    }

    @Test fun widgetsFitDetectsOverflowAndOverlap() {
        assertTrue(LauncherGrid.widgetsFit(page(0 to widget("w", 2, 2))))
        assertFalse(LauncherGrid.widgetsFit(page(3 to widget("w", 2, 1))))
        assertFalse(LauncherGrid.widgetsFit(page(12 to widget("w", 1, 2))))
        assertFalse(LauncherGrid.widgetsFit(page(0 to widget("w", 2, 2), 5 to folder("a"))))
    }

    @Test fun findPlacementPrefersRequestedCell() {
        val empty = page()
        assertEquals(0, LauncherGrid.findPlacement(empty, 2, 2, null))
        assertEquals(10, LauncherGrid.findPlacement(empty, 2, 2, 10))
        assertEquals(0, LauncherGrid.findPlacement(empty, 2, 2, 3))
        assertEquals(2, LauncherGrid.findPlacement(page(0 to widget("w", 2, 2)), 2, 2, null))
        val full = page(*(0 until 16).map { it to folder("f$it") }.toTypedArray())
        assertEquals(-1, LauncherGrid.findPlacement(full, 1, 1, null))
    }

    @Test fun placeShrinkingReducesHeightThenWidth() {
        val rowsBusy = page(*(4 until 16).map { it to folder("f$it") }.toTypedArray())
        assertEquals(LauncherGrid.Placement(0, 4, 1), LauncherGrid.placeShrinking(rowsBusy, 4, 2, 1, null))
        val oneFree = page(*(1 until 16).map { it to folder("f$it") }.toTypedArray())
        assertEquals(LauncherGrid.Placement(0, 1, 1), LauncherGrid.placeShrinking(oneFree, 4, 2, 1, null))
        assertNull(LauncherGrid.placeShrinking(oneFree, 4, 2, 2, null))
    }

    @Test fun moveItemIntoEmptyCellLeavesOriginalUntouched() {
        val a = folder("a")
        val p = page(0 to a)
        val (grid, target) = LauncherGrid.moveItem(p, 0, 0, 1)!!
        assertEquals(1, target)
        assertSame(a, grid[1])
        assertTrue(grid[0] is LauncherItem.Empty)
        assertSame(a, p[0])
    }

    @Test fun moveItemSwapsWithNeighbour() {
        val a = folder("a")
        val b = folder("b")
        val (grid, target) = LauncherGrid.moveItem(page(0 to a, 1 to b), 0, 0, 1)!!
        assertEquals(1, target)
        assertSame(a, grid[1])
        assertSame(b, grid[0])
    }

    @Test fun moveItemJumpsOverWidget() {
        val a = folder("a")
        val w = widget("w", 2, 2)
        // ווידג'ט 2x2 בעמודות 1-2: הפריט מדלג עד עמודה 3
        val (grid, target) = LauncherGrid.moveItem(page(0 to a, 1 to w), 0, 0, 1)!!
        assertEquals(3, target)
        assertSame(a, grid[3])
        assertSame(w, grid[1])
        assertTrue(LauncherGrid.widgetsFit(grid))
    }

    @Test fun moveItemStopsAtEdgesAndIgnoresEmptyCells() {
        assertNull(LauncherGrid.moveItem(page(3 to folder("a")), 3, 0, 1))
        assertNull(LauncherGrid.moveItem(page(0 to folder("a")), 0, -1, 0))
        assertNull(LauncherGrid.moveItem(page(), 5, 0, 1))
        assertNull(LauncherGrid.moveItem(page(0 to folder("a")), 0, 0, 0))
    }

    @Test fun moveWidgetDownAndBlocked() {
        val w = widget("w", 2, 2)
        val (grid, target) = LauncherGrid.moveItem(page(0 to w), 0, 1, 0)!!
        assertEquals(4, target)
        assertSame(w, grid[4])
        assertEquals("w", occupant(grid, 9))
        assertNull(occupant(grid, 1))
        // תיקייה בשורה 2 חוסמת כל מקום למטה
        assertNull(LauncherGrid.moveItem(page(0 to w, 8 to folder("a")), 0, 1, 0))
    }

    @Test fun swapRejectsOccupiedCellsAndRestoresMarks() {
        val a = folder("a")
        val b = folder("b")
        val swapped = LauncherGrid.swap(page(0 to a, 15 to b), 0, 15)!!
        assertSame(b, swapped[0])
        assertSame(a, swapped[15])

        val p = page(0 to widget("w", 2, 2), 8 to a)
        assertNull(LauncherGrid.swap(p, 8, 5))
        // ווידג'ט 2x2 בעמודה 3 גולש מהרשת - נדחה, והסימון של העמוד המקורי נשמר
        assertNull(LauncherGrid.swap(p, 0, 3))
        assertEquals("w", occupant(p, 1))
        assertEquals("w", occupant(p, 5))
        assertNull(occupant(p, 7))
    }

    @Test fun moveBetweenPages() {
        val a = folder("a")
        val (from, to) = LauncherGrid.moveBetweenPages(page(0 to a), 0, page(), 3)!!
        assertTrue(from[0] is LauncherItem.Empty)
        assertSame(a, to[3])

        val target = page(0 to widget("w", 2, 2))
        assertNull(LauncherGrid.moveBetweenPages(page(0 to a), 0, target, 5))
        assertEquals("w", occupant(target, 5))
    }

    @Test fun focusTargetResolvesWidgetCells() {
        val p = page(0 to widget("w", 2, 2))
        assertEquals(0, LauncherGrid.focusTarget(p, 5))
        assertEquals(7, LauncherGrid.focusTarget(p, 7))
        assertNull(LauncherGrid.focusTarget(p, 99))
        val ghost = page().also { it[2] = LauncherItem.Empty(isOccupiedBy = "gone") }
        assertNull(LauncherGrid.focusTarget(ghost, 2))
    }

    @Test fun normalizeFocusClampsAndSkipsHiddenCells() {
        val p = page(0 to widget("w", 2, 2))
        assertEquals(15, LauncherGrid.normalizeFocus(p, 99))
        assertEquals(0, LauncherGrid.normalizeFocus(p, 1))
        assertEquals(0, LauncherGrid.normalizeFocus(p, -3))
        assertEquals(0, LauncherGrid.normalizeFocus(emptyList(), 3))
    }

    @Test fun homePageFollowsAddedAndRemovedPages() {
        assertEquals(1, LauncherGrid.homeAfterAddPage(0, 0))
        assertEquals(1, LauncherGrid.homeAfterAddPage(1, 2))
        assertEquals(1, LauncherGrid.homeAfterRemovePage(2, 0, 2))
        assertEquals(1, LauncherGrid.homeAfterRemovePage(1, 1, 2))
        assertEquals(1, LauncherGrid.homeAfterRemovePage(2, 2, 2))
        assertEquals(0, LauncherGrid.homeAfterRemovePage(0, 1, 1))
    }
}
