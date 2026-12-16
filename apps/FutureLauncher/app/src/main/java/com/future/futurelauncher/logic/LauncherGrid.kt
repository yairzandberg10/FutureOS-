package com.future.futurelauncher.logic

import com.future.futurelauncher.ui.LauncherItem
import java.util.Collections

/**
 * לוגיקת הרשת של מסך הבית (4x4) בלי android/Compose: סימון תאים שווידג'ט
 * תופס, מיקום ווידג'ט, הזזה במצב סידור, החלפה, עמודים ופוקוס.
 * נבדקת ב-LauncherGridTest.
 */
object LauncherGrid {
    const val COLUMNS = 4
    const val ROWS = 4
    const val PAGE_SIZE = COLUMNS * ROWS

    /** עמוד ריק בגודל מלא. */
    fun emptyPage(): List<LauncherItem> = List(PAGE_SIZE) { LauncherItem.Empty() }

    /** משלים עמוד בתאים ריקים עד 16. */
    fun padPage(items: MutableList<LauncherItem>): MutableList<LauncherItem> {
        while (items.size < PAGE_SIZE) items.add(LauncherItem.Empty())
        return items
    }

    /** מחלק פריטים לעמודים של 16, כל עמוד משולם בתאים ריקים. */
    fun paginate(items: List<LauncherItem>): List<MutableList<LauncherItem>> =
        items.chunked(PAGE_SIZE).map { padPage(it.toMutableList()) }

    /**
     * מספר התאים של ווידג'ט בציר אחד: targetCells (API 31) אם הוגדר, אחרת
     * הנוסחה הקלאסית של אנדרואיד ((dp + 30) / 70), בין 1 ל-[max].
     */
    fun cellsFor(targetCells: Int, minSizeDp: Float, max: Int): Int {
        val cells = if (targetCells > 0) targetCells else ((minSizeDp + 30) / 70).toInt()
        return cells.coerceIn(1, max)
    }

    /** מסמן מחדש את התאים הריקים שכל ווידג'ט תופס (חוץ מתא העוגן שלו). משנה את התאים במקום. */
    fun recalculateOccupiedSlots(items: MutableList<LauncherItem>) {
        items.forEach { item -> if (item is LauncherItem.Empty) item.isOccupiedBy = null }
        items.forEachIndexed { idx, item ->
            if (item is LauncherItem.Widget) {
                for (y in 0 until item.spanY) {
                    for (x in 0 until item.spanX) {
                        if (x == 0 && y == 0) continue
                        val occupiedIndex = idx + y * COLUMNS + x
                        if (occupiedIndex < items.size && items[occupiedIndex] is LauncherItem.Empty) {
                            (items[occupiedIndex] as LauncherItem.Empty).isOccupiedBy = item.id
                        }
                    }
                }
            }
        }
    }

    /** האם כל ווידג'ט בעמוד נכנס כולו לרשת ולא מכסה פריט אחר. */
    fun widgetsFit(items: List<LauncherItem>): Boolean {
        items.forEachIndexed { idx, item ->
            if (item !is LauncherItem.Widget) return@forEachIndexed
            val col = idx % COLUMNS
            val row = idx / COLUMNS
            if (col + item.spanX > COLUMNS || row + item.spanY > ROWS) return false
            for (y in 0 until item.spanY) for (x in 0 until item.spanX) {
                if (x == 0 && y == 0) continue
                val cell = items.getOrNull(idx + y * COLUMNS + x) ?: return false
                if (cell !is LauncherItem.Empty) return false
                if (cell.isOccupiedBy != null && cell.isOccupiedBy != item.id) return false
            }
        }
        return true
    }

    /** התא הראשון שממנו ווידג'ט בגודל הזה נכנס כולו לתאים ריקים, או -1. [preferred] קודם אם מתאים. */
    fun findPlacement(items: List<LauncherItem>, spanX: Int, spanY: Int, preferred: Int?): Int {
        fun fits(start: Int): Boolean {
            if (start < 0) return false
            val col = start % COLUMNS
            val row = start / COLUMNS
            if (col + spanX > COLUMNS || row + spanY > ROWS) return false
            for (y in 0 until spanY) for (x in 0 until spanX) {
                val cell = items.getOrNull(start + y * COLUMNS + x) ?: return false
                if (cell !is LauncherItem.Empty || cell.isOccupiedBy != null) return false
            }
            return true
        }
        if (preferred != null && fits(preferred)) return preferred
        return items.indices.firstOrNull { fits(it) } ?: -1
    }

    /** מיקום וגודל של ווידג'ט חדש. */
    data class Placement(val index: Int, val spanX: Int, val spanY: Int)

    /**
     * מיקום לווידג'ט: אם לא נכנס בגודל המלא - מצמצמים (קודם גובה עד 1, אחר כך
     * רוחב עד [minSpanX]) לפני שמוותרים. null אם אין מקום בכלל.
     */
    fun placeShrinking(items: List<LauncherItem>, spanX: Int, spanY: Int, minSpanX: Int, preferred: Int?): Placement? {
        var sx = spanX
        var sy = spanY
        var target = findPlacement(items, sx, sy, preferred)
        while (target == -1 && (sx > minSpanX || sy > 1)) {
            if (sy > 1) sy-- else sx--
            target = findPlacement(items, sx, sy, preferred)
        }
        return if (target == -1) null else Placement(target, sx, sy)
    }

    /**
     * מצב הזזה: מזיז את הפריט שב-[from] צעד בכיוון ([dRow], [dCol]). פריט רגיל
     * מדלג מעל ווידג'ט עד התא הפנוי (או הפריט) הבא; ווידג'ט זז אם כל התאים
     * החדשים פנויים, ואם לא - מנסה צעד נוסף. מחזיר את העמוד החדש והמיקום, או null.
     * [current] לא משתנה.
     */
    fun moveItem(current: List<LauncherItem>, from: Int, dRow: Int, dCol: Int): Pair<List<LauncherItem>, Int>? {
        val base = current.map { if (it is LauncherItem.Empty) it.copy(isOccupiedBy = null) else it }
        val item = base.getOrNull(from) ?: return null
        if (item is LauncherItem.Empty) return null
        if (dRow == 0 && dCol == 0) return null
        val spanX = (item as? LauncherItem.Widget)?.spanX ?: 1
        val spanY = (item as? LauncherItem.Widget)?.spanY ?: 1
        var row = from / COLUMNS + dRow
        var col = from % COLUMNS + dCol
        while (row in 0..ROWS - spanY && col in 0..COLUMNS - spanX) {
            val target = row * COLUMNS + col
            val grid = base.map { if (it is LauncherItem.Empty) it.copy(isOccupiedBy = null) else it }.toMutableList()
            grid[from] = LauncherItem.Empty()
            recalculateOccupiedSlots(grid)
            val placed = if (spanX == 1 && spanY == 1) {
                when (val there = grid[target]) {
                    is LauncherItem.Empty -> if (there.isOccupiedBy == null) {
                        grid[target] = item
                        true
                    } else false
                    else -> {
                        grid[from] = there
                        grid[target] = item
                        true
                    }
                }
            } else {
                val free = (0 until spanY).all { y ->
                    (0 until spanX).all { x ->
                        val cell = grid.getOrNull(target + y * COLUMNS + x)
                        cell is LauncherItem.Empty && cell.isOccupiedBy == null
                    }
                }
                if (free) grid[target] = item
                free
            }
            if (placed) {
                recalculateOccupiedSlots(grid)
                if (widgetsFit(grid)) return grid to target
            }
            row += dRow
            col += dCol
        }
        return null
    }

    /**
     * מחליף שני תאים באותו עמוד. null אם אחד מהם תא שווידג'ט תופס, או שאחרי
     * ההחלפה ווידג'ט לא נכנס (ואז הסימון של [items] משוחזר).
     */
    fun swap(items: List<LauncherItem>, from: Int, to: Int): MutableList<LauncherItem>? {
        val pageItems = items.toMutableList()
        val itemFrom = pageItems[from]
        val itemTo = pageItems[to]
        if ((itemTo is LauncherItem.Empty && itemTo.isOccupiedBy != null) ||
            (itemFrom is LauncherItem.Empty && itemFrom.isOccupiedBy != null)
        ) return null
        Collections.swap(pageItems, from, to)
        recalculateOccupiedSlots(pageItems)
        if (!widgetsFit(pageItems)) {
            // התאים הריקים משותפים עם העמוד הנוכחי - מחזירים את הסימון שלהם
            recalculateOccupiedSlots(items.toMutableList())
            return null
        }
        return pageItems
    }

    /**
     * מחליף תא בעמוד אחד בתא בעמוד אחר. מחזיר את שני העמודים החדשים, או null
     * אם ההעברה לא חוקית (ואז הסימון של שני העמודים המקוריים משוחזר).
     */
    fun moveBetweenPages(
        fromItems: List<LauncherItem>,
        fromIndex: Int,
        toItems: List<LauncherItem>,
        toIndex: Int,
    ): Pair<MutableList<LauncherItem>, MutableList<LauncherItem>>? {
        val fromPageItems = fromItems.toMutableList()
        val toPageItems = toItems.toMutableList()
        val itemFrom = fromPageItems[fromIndex]
        val itemTo = toPageItems[toIndex]
        // ווידג'ט לא נכנס/יוצא דרך תא שווידג'ט אחר תופס (השאר נבדק ב-widgetsFit)
        if ((itemFrom is LauncherItem.Widget || itemTo is LauncherItem.Widget) &&
            ((itemFrom is LauncherItem.Empty && itemFrom.isOccupiedBy != null) ||
                (itemTo is LauncherItem.Empty && itemTo.isOccupiedBy != null))
        ) return null
        fromPageItems[fromIndex] = itemTo
        toPageItems[toIndex] = itemFrom
        recalculateOccupiedSlots(fromPageItems)
        recalculateOccupiedSlots(toPageItems)
        if (!widgetsFit(fromPageItems) || !widgetsFit(toPageItems)) {
            recalculateOccupiedSlots(fromItems.toMutableList())
            recalculateOccupiedSlots(toItems.toMutableList())
            return null
        }
        return fromPageItems to toPageItems
    }

    /** האינדקס שהפוקוס צריך לנחות עליו עבור תא: התא עצמו, או הווידג'ט שתופס אותו. */
    fun focusTarget(items: List<LauncherItem>, i: Int): Int? {
        val cell = items.getOrNull(i) ?: return null
        val owner = (cell as? LauncherItem.Empty)?.isOccupiedBy ?: return i
        return items.indexOfFirst { it is LauncherItem.Widget && it.id == owner }.takeIf { it >= 0 }
    }

    /** מתקן מיקום פוקוס שיצא מהטווח או נפל על משבצת נסתרת. */
    fun normalizeFocus(items: List<LauncherItem>, index: Int): Int {
        if (items.isEmpty()) return 0
        val clamped = index.coerceIn(0, items.size - 1)
        return focusTarget(items, clamped)
            ?: items.indices.firstOrNull { focusTarget(items, it) == it }
            ?: 0
    }

    /** דף הבית אחרי הוספת עמוד ב-[atIndex]: עמוד שנוסף לפניו (או במקומו) דוחף אותו קדימה. */
    fun homeAfterAddPage(home: Int, atIndex: Int): Int = if (home >= atIndex) home + 1 else home

    /** דף הבית אחרי מחיקת העמוד [removed], כשנשארו [newPageCount] עמודים. */
    fun homeAfterRemovePage(home: Int, removed: Int, newPageCount: Int): Int {
        val shifted = if (removed < home) home - 1 else home
        return shifted.coerceIn(0, (newPageCount - 1).coerceAtLeast(0))
    }
}
