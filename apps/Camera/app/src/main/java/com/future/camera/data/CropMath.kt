package com.future.camera.data

/**
 * חישובי חיתוך טהורים (בלי android.*) לעיבוד התמונה: כדי לסובב ולחתוך ריבוע
 * בפעולת createBitmap אחת, במקום ביטמפ מלא מסובב ואז עוד ביטמפ חתוך.
 * נבדק ב-CropMathTest.
 */
object CropMath {

    /**
     * המלבן (x, y, רוחב, גובה) בתמונה המקורית ([width]×[height], לפני סיבוב),
     * שסיבובו ב-[rotation] מעלות (עם כיוון השעון, כמו Matrix.postRotate) נותן
     * בדיוק את הריבוע המרכזי של התמונה המסובבת - אותם פיקסלים כמו "לסובב
     * הכל ואז לחתוך באמצע". null לסיבוב שאינו כפולה של 90.
     */
    fun squareSourceRect(width: Int, height: Int, rotation: Int): IntArray? {
        val r = ((rotation % 360) + 360) % 360
        val side = minOf(width, height)
        val rotatedW = if (r % 180 == 0) width else height
        val rotatedH = if (r % 180 == 0) height else width
        // הריבוע המרכזי בקואורדינטות של התמונה המסובבת (כמו בקוד הישן).
        val cx = (rotatedW - side) / 2
        val cy = (rotatedH - side) / 2
        return when (r) {
            0 -> intArrayOf(cx, cy, side, side)
            90 -> intArrayOf(cy, height - cx - side, side, side)
            180 -> intArrayOf(width - cx - side, height - cy - side, side, side)
            270 -> intArrayOf(width - cy - side, cx, side, side)
            else -> null
        }
    }
}
