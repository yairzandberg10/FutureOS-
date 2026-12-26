package com.future.transfer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.future.transfer.R
import com.future.transfer.protocol.Kinds
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** The display inside studio_phone.webp, as parts of the picture: x, y, width, height. */
private val DISPLAY = floatArrayOf(18.2f / 198, 28.8f / 479, 161.2f / 198, 241.9f / 479)

private val WALLPAPER = arrayOf(
    0f to Color(0xFFEFB6C9), 0.4f to Color(0xFFDD90A8), 0.72f to Color(0xFF8A4668), 0.86f to Color(0xFF2C1746), 1f to Color(0xFF1B0D30),
)
private const val FLYING = 16

/**
 * The new phone with its screen on. [kinds] are the things on their way into it, drawn as small tiles
 * that rise from below and shrink into the display; empty while nothing moves.
 */
@Composable
fun NewPhone(kinds: List<String>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val phone = ImageBitmap.imageResource(R.drawable.studio_phone)
    val tiles = remember { Tiles(ResourcesCompat.getFont(context, R.font.heebo_bold)) }
    val still = still()
    var t by remember { mutableFloatStateOf(0f) }
    val moving = kinds.isNotEmpty() && !still
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { t += ((it - last) / 1e9f).coerceAtMost(0.05f); last = it }
    }
    Canvas(modifier) {
        val h = minOf(size.height * 0.74f, size.width * 1.7f)
        val w = h * phone.width / phone.height
        val left = (size.width - w) / 2
        drawImage(phone, dstOffset = IntOffset(left.toInt(), 0), dstSize = IntSize(w.toInt(), h.toInt()))
        val display = Offset(left + w * DISPLAY[0], h * DISPLAY[1])
        val box = Size(w * DISPLAY[2], h * DISPLAY[3])
        drawRoundRect(Brush.verticalGradient(*WALLPAPER, startY = display.y, endY = display.y + box.height), display, box, CornerRadius(w * 0.02f))
        if (!moving) return@Canvas
        val to = Offset(display.x + box.width / 2, display.y + box.height * 0.55f)
        val z = 58.dp.toPx()
        for (i in 0 until FLYING) {
            val run = t * 0.42f + i / FLYING.toFloat()
            val q = run - floor(run)
            val r = random(i + 3)
            val ease = q * q * (3 - 2 * q)
            val x = (0.06f + 0.88f * r) * size.width * (1 - ease) + to.x * ease
            val y = (size.height - z * 0.6f) * (1 - q.pow(0.8f)) + to.y * q.pow(0.8f)
            val side = z * (1.05f - 0.73f * ease)
            val kind = kinds[i % kinds.size].let { if (it == Kinds.CONTACTS || i % 3 != 2) it else kinds[(i / 3) % kinds.size] }
            rotate((r - 0.5f) * 30 * (1 - q), Offset(x, y)) {
                drawImage(
                    tiles.of(kind, i), dstOffset = IntOffset((x - side / 2).toInt(), (y - side / 2).toInt()), dstSize = IntSize(side.toInt(), side.toInt()),
                    alpha = (q * 6).coerceAtMost(1f) * ((1 - q) * 7).coerceAtMost(1f),
                )
            }
        }
    }
}

private fun random(i: Int): Float { val x = abs(sin(i * 127.1f + 3f) * 4375.85f); return x - floor(x) }
