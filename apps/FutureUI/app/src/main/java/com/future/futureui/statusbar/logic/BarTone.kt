package com.future.futureui.statusbar.logic

/**
 * החישובים של גוון שורת המצב, בלי אנדרואיד - כדי שאפשר לבדוק אותם ב-JUnit.
 *
 * [measure] מקבל את הפיקסלים של הרצועה שמתחת לשורה בלבד (מערך אחד, שורה אחרי
 * שורה) ולא ביטמפ של המסך כולו: קריאה אחת ל-getPixels במקום אלפי קריאות
 * ל-getPixel.
 */
object BarTone {

    /** מה נמדד ברצועה: הבהירות הממוצעת, והצבע השולט אם יש כזה. */
    data class Sample(val luma: Float, val dominant: Int?)

    fun relativeLuma(c: Int): Float {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return ((0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0).toFloat()
    }

    /**
     * הבהירות הממוצעת של הרצועה, ובנוסף הצבע השולט - הפיקסלים מקובצים לפי 4 ביטים
     * לערוץ, ואם קבוצה אחת מכסה לפחות 55% מהדגימות מוחזר הממוצע שלה. רצועה
     * מעורבת (טפט, תמונה) - dominant = null. נדגם כל [stepX] פיקסל בשורה וכל
     * [stepY] שורה, כמו קודם.
     */
    fun measure(pixels: IntArray, width: Int, rows: Int, stepX: Int = 8, stepY: Int = 4): Sample {
        if (width <= 0 || rows <= 0) return Sample(0f, null)
        val usableRows = minOf(rows, pixels.size / width)
        var sum = 0.0
        var count = 0
        val hits = IntArray(4096)
        val sumR = LongArray(4096)
        val sumG = LongArray(4096)
        val sumB = LongArray(4096)
        var y = 0
        while (y < usableRows) {
            val row = y * width
            var x = 0
            while (x < width) {
                val c = pixels[row + x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
                count++
                val bucket = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                hits[bucket]++
                sumR[bucket] += r.toLong()
                sumG[bucket] += g.toLong()
                sumB[bucket] += b.toLong()
                x += stepX
            }
            y += stepY
        }
        if (count == 0) return Sample(0f, null)
        var best = 0
        for (i in 1 until hits.size) if (hits[i] > hits[best]) best = i
        val n = hits[best]
        val dominant = if (n >= count * 0.55f) {
            val r = (sumR[best] / n).toInt()
            val g = (sumG[best] / n).toInt()
            val b = (sumB[best] / n).toInt()
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        } else null
        return Sample((sum / count).toFloat(), dominant)
    }

    /**
     * כמה לחכות לפני דגימה שבאה מלחיצת מקש (ולא ממעבר חלון). לחיצות רצופות דוחות
     * אותה עד שהמשתמש עוצר ([debounceMs]), ובין שתי דגימות כאלה עוברות לפחות
     * [minGapMs] - כך שגלילה ברשימה לא מצלמת את המסך על כל מקש. הדגימה נדחית
     * ולא מבוטלת, אז השורה עדיין מתעדכנת אחרי מעבר מסך בתוך אפליקציה.
     */
    fun keyDrivenDelay(now: Long, lastShotAt: Long, debounceMs: Long, minGapMs: Long): Long {
        val sinceLast = now - lastShotAt
        val gapLeft = if (lastShotAt <= 0L || sinceLast >= minGapMs) 0L else minGapMs - sinceLast
        return maxOf(debounceMs, gapLeft)
    }

    /**
     * האם לתזמן מחדש דגימה ל-[target] כשכבר מתוזמנת אחת ל-[pendingAt] (0 = אין).
     * דגימה שבאה ממקש לא דוחה דגימה מוקדמת יותר שכבר ממתינה (למשל זו של מעבר
     * חלון, אחרי 40ms) - אחרת השורה הייתה מחליפה צבע באיחור.
     */
    fun shouldReplace(now: Long, pendingAt: Long, target: Long): Boolean =
        pendingAt <= now || target < pendingAt
}
