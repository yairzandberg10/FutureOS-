package com.future.transfer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.future.transfer.protocol.Kinds
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor
import kotlin.math.sin

/** Small drawings of what moves: faces of contacts, photos, messages, songs. Drawn once and then only moved around. */
class Tiles(private val face: Typeface?) {
    private val made = ConcurrentHashMap<String, ImageBitmap>()

    fun of(kind: String, i: Int): ImageBitmap {
        val n = Math.floorMod(i, 12)
        return made.getOrPut("$kind$n") { draw(kind, n) }
    }

    private fun draw(kind: String, i: Int): ImageBitmap {
        val b = Bitmap.createBitmap(Z, Z, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val z = Z.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (kind == Kinds.CONTACTS) {
            p.color = FACES[i % FACES.size]
            c.drawCircle(z / 2, z / 2, z / 2, p)
            p.color = if (i % FACES.size == 2) INK else WHITE
            p.typeface = face; p.textSize = z * 0.52f; p.textAlign = Paint.Align.CENTER
            c.drawText(LETTERS[i % LETTERS.length].toString(), z / 2, z / 2 - (p.ascent() + p.descent()) / 2, p)
            return b.asImageBitmap()
        }
        c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, z, z), z * 0.2f, z * 0.2f, Path.Direction.CW) })
        fun fill(color: Int) { p.style = Paint.Style.FILL; p.color = color; c.drawRect(0f, 0f, z, z, p) }
        when (kind) {
            Kinds.PHOTOS, Kinds.WALLPAPER -> photo(c, i)
            Kinds.VIDEOS -> {
                photo(c, i + 3)
                p.color = 0x66000000; c.drawCircle(z / 2, z / 2, z * 0.25f, p)
                p.color = WHITE
                c.drawPath(Path().apply { moveTo(z * 0.44f, z * 0.38f); lineTo(z * 0.63f, z * 0.5f); lineTo(z * 0.44f, z * 0.62f); close() }, p)
            }
            Kinds.SMS -> {
                fill(if (i % 2 == 1) WHITE else INK)
                p.color = if (i % 2 == 1) INK else WHITE
                floatArrayOf(0.8f, 0.62f, 0.4f).forEachIndexed { j, w ->
                    val y = z * (0.28f + 0.18f * j)
                    c.drawRoundRect(z * (0.86f - w * 0.72f), y, z * 0.86f, y + z * 0.085f, z * 0.04f, z * 0.04f, p)
                }
            }
            Kinds.MUSIC, Kinds.SOUNDS -> {
                fill(intArrayOf(RED, 0xFF17171A.toInt(), 0xFFF1F1F3.toInt(), 0xFFB3182C.toInt())[i % 4])
                p.color = if (i % 4 == 2) RED else WHITE
                c.save(); c.rotate(-17f, z * 0.38f, z * 0.68f); c.drawOval(z * 0.25f, z * 0.58f, z * 0.51f, z * 0.78f, p); c.restore()
                c.drawRect(z * 0.47f, z * 0.24f, z * 0.525f, z * 0.69f, p)
                c.drawPath(Path().apply { moveTo(z * 0.47f, z * 0.24f); lineTo(z * 0.72f, z * 0.3f); lineTo(z * 0.72f, z * 0.42f); lineTo(z * 0.47f, z * 0.36f); close() }, p)
            }
            Kinds.CALLS -> {
                fill(if (i % 2 == 0) 0xFF2A2A2F.toInt() else 0xFFE9E9EE.toInt())
                p.style = Paint.Style.STROKE; p.strokeWidth = z * 0.13f; p.strokeCap = Paint.Cap.ROUND
                p.color = if (i % 2 == 0) WHITE else INK
                c.drawArc(z * 0.24f, z * -0.16f, z * 1.12f, z * 0.72f, 100f, 72f, false, p)
            }
            Kinds.CALENDAR -> {
                fill(WHITE)
                p.color = RED; c.drawRect(0f, 0f, z, z * 0.26f, p)
                p.color = INK; p.typeface = face; p.textSize = z * 0.5f; p.textAlign = Paint.Align.CENTER
                c.drawText("${i * 5 % 28 + 1}", z / 2, z * 0.8f, p)
            }
            Kinds.SETTINGS -> {
                fill(0xFFE9E9EE.toInt())
                p.strokeWidth = z * 0.06f; p.strokeCap = Paint.Cap.ROUND
                floatArrayOf(0.36f, 0.64f).forEachIndexed { j, y ->
                    p.color = INK; c.drawLine(z * 0.22f, z * y, z * 0.78f, z * y, p)
                    p.color = RED; c.drawCircle(z * (if (j == 1) 0.38f else 0.62f), z * y, z * 0.1f, p)
                }
            }
            else -> {
                fill(if (i % 2 == 0) WHITE else 0xFFD9D9DE.toInt())
                p.color = INK
                for (j in 0..3) c.drawRoundRect(z * (if (j == 3) 0.5f else 0.24f), z * (0.26f + 0.14f * j), z * 0.76f, z * (0.32f + 0.14f * j), z * 0.03f, z * 0.03f, p)
            }
        }
        return b.asImageBitmap()
    }

    /** A made-up view: sky, sun, two hills and sometimes two people. */
    private fun photo(c: Canvas, i: Int) {
        val z = Z.toFloat()
        val s = VIEWS[i % VIEWS.size]
        fun r(n: Int): Float { val x = sin(i * 91.7 + n * 47.3) * 10000; return (x - floor(x)).toFloat() }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, z, intArrayOf(s[0], s[1]), floatArrayOf(0f, 0.62f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, z, z, p)
        p.shader = null
        if (r(1) > 0.35f) { p.color = 0xE6FFFFFF.toInt(); c.drawCircle(z * (0.2f + 0.6f * r(2)), z * (0.22f + 0.2f * r(3)), z * 0.075f, p) }
        for (j in 0..1) {
            p.color = s[2 + j]
            val y = z * (0.58f + 0.17f * j)
            c.drawPath(Path().apply {
                moveTo(0f, z); lineTo(0f, y + z * 0.1f * r(4 + j))
                cubicTo(z * 0.3f, y - z * 0.22f * r(6 + j), z * 0.6f, y + z * 0.2f * r(8 + j), z, y - z * 0.08f * r(10 + j))
                lineTo(z, z); close()
            }, p)
        }
        if (r(12) > 0.55f) {
            p.color = s[3]
            val x = z * (0.25f + 0.5f * r(13)); val y = z * 0.72f
            for (n in 0..1) {
                c.drawCircle(x + n * z * 0.1f, y - z * 0.1f, z * 0.035f, p)
                c.drawRect(x + n * z * 0.1f - z * 0.03f, y - z * 0.07f, x + n * z * 0.1f + z * 0.03f, y + z * 0.09f, p)
            }
        }
    }

    private companion object {
        const val Z = 112
        const val INK = 0xFF121214.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF3434.toInt()
        const val LETTERS = "משדנארלי"
        val FACES = intArrayOf(0xFF2A2A2F.toInt(), 0xFF6B6B74.toInt(), 0xFFD9D9DE.toInt(), RED, 0xFF47474F.toInt(), 0xFF9A9AA4.toInt())
        val VIEWS = listOf(
            intArrayOf(0xFF8EC5E8.toInt(), 0xFFF3D9B0.toInt(), 0xFF5D7F95.toInt(), 0xFF2C4A5C.toInt()),
            intArrayOf(0xFFF6B98A.toInt(), 0xFFFBE3C0.toInt(), 0xFFB5584A.toInt(), 0xFF5A2B3C.toInt()),
            intArrayOf(0xFFBFE0C8.toInt(), 0xFFEEF6DF.toInt(), 0xFF5F9A6C.toInt(), 0xFF2B5540.toInt()),
            intArrayOf(0xFFD8D3EA.toInt(), 0xFFF7E6EA.toInt(), 0xFF8A7BB0.toInt(), 0xFF463A6B.toInt()),
            intArrayOf(0xFFFFD98F.toInt(), 0xFFFFF1CF.toInt(), 0xFFE08A3C.toInt(), 0xFF8A4A22.toInt()),
            intArrayOf(0xFFA9D6DD.toInt(), 0xFFE9F5F2.toInt(), 0xFF3F8B98.toInt(), 0xFF1D4B58.toInt()),
        )
    }
}
