package com.future.camera.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {

    /** תמונה כמטריצה של מזהי פיקסלים: [y][x] = y * w + x. */
    private fun image(w: Int, h: Int) = Array(h) { y -> IntArray(w) { x -> y * w + x } }

    /** סיבוב עם כיוון השעון (כמו Matrix.postRotate על ציר y שיורד למטה). */
    private fun rotate(img: Array<IntArray>, deg: Int): Array<IntArray> {
        var cur = img
        repeat(((deg % 360) + 360) % 360 / 90) {
            val h = cur.size; val w = cur[0].size
            // (x, y) → (h - 1 - y, x) בפיקסלים
            cur = Array(w) { ny -> IntArray(h) { nx -> cur[h - 1 - nx][ny] } }
        }
        return cur
    }

    private fun crop(img: Array<IntArray>, x: Int, y: Int, w: Int, h: Int) =
        Array(h) { dy -> IntArray(w) { dx -> img[y + dy][x + dx] } }

    /** הדרך הישנה: לסובב הכל ואז לחתוך ריבוע באמצע. */
    private fun oldWay(img: Array<IntArray>, deg: Int): Array<IntArray> {
        val rot = rotate(img, deg)
        val w = rot[0].size; val h = rot.size
        val side = minOf(w, h)
        return crop(rot, (w - side) / 2, (h - side) / 2, side, side)
    }

    /** הדרך החדשה: לחתוך מהמקור את המלבן המחושב ואז לסובב. */
    private fun newWay(img: Array<IntArray>, deg: Int): Array<IntArray> {
        val r = CropMath.squareSourceRect(img[0].size, img.size, deg)!!
        return rotate(crop(img, r[0], r[1], r[2], r[3]), deg)
    }

    @Test fun sameAsRotateThenCropForAllRotationsAndShapes() {
        val sizes = listOf(8 to 6, 6 to 8, 7 to 4, 4 to 7, 9 to 9, 5 to 2, 2 to 5, 10 to 3)
        for ((w, h) in sizes) for (deg in listOf(0, 90, 180, 270)) {
            val img = image(w, h)
            val expected = oldWay(img, deg)
            val actual = newWay(img, deg)
            assertEquals("w=$w h=$h deg=$deg", expected.size, actual.size)
            for (i in expected.indices) assertArrayEquals("w=$w h=$h deg=$deg row=$i", expected[i], actual[i])
        }
    }

    @Test fun rectStaysInsideImage() {
        for ((w, h) in listOf(4000 to 3000, 3000 to 4000, 4001 to 2999)) for (deg in listOf(0, 90, 180, 270)) {
            val r = CropMath.squareSourceRect(w, h, deg)!!
            assertTrue("w=$w h=$h deg=$deg ${r.toList()}", r[0] >= 0 && r[1] >= 0 && r[0] + r[2] <= w && r[1] + r[3] <= h)
        }
    }

    @Test fun nonRightAngleIsNull() {
        assertNull(CropMath.squareSourceRect(10, 10, 45))
        assertArrayEquals(intArrayOf(1, 0, 6, 6), CropMath.squareSourceRect(8, 6, -360)!!)
    }
}
