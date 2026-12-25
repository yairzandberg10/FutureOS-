package com.future.setup.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import com.future.setup.R
import com.future.setup.s
import com.future.sharednav.theme.FutureMotion
import com.future.transfer.protocol.Kinds
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** What stands between the two phones. */
enum class Link { NONE, WIFI, CABLE, DOTS }

/** What is on a phone's display in the picture. */
enum class Display { WALL, NUMBER, ACCEPT, STORE, CHOICES, SIM }

/**
 * The old phone and the new one, side by side, over several scenes: they stay in the room while the words
 * change. Everything about them is said here, and [PairView] moves them there.
 */
data class PairPose(
    val old: String? = null,
    val link: Link = Link.NONE,
    val oldShows: Display = Display.WALL,
    val newShows: Display = Display.WALL,
    /** Up by this much, to leave room for the words. */
    val lift: Int = 46,
    /** Things move across. Null when nothing does, [Moving.busy] false when they have all arrived. */
    val moving: Moving? = null,
    /** Only the new phone, in the middle, with what arrived on it. */
    val alone: Boolean = false,
    /** Neither of them. */
    val away: Boolean = false,
    /** The line between them is cut. */
    val faded: Boolean = false,
)

data class Moving(val kind: String, val all: List<String>, val busy: Boolean)

private class OldPhone(val image: Int, val place: Place, val screen: Place, val keys: Boolean)

private fun oldPhone(id: String) = when (id) {
    "iphone" -> OldPhone(R.drawable.studio_pair_iphone, Art.pairIphone, Art.pairIphoneScreen, false)
    "nokia" -> OldPhone(R.drawable.studio_pair_nokia, Art.pairNokia, Art.pairNokiaScreen, true)
    "navi" -> OldPhone(R.drawable.studio_pair_navi, Art.pairNavi, Art.pairNaviScreen, true)
    else -> OldPhone(R.drawable.studio_pair_android, Art.pairAndroid, Art.pairAndroidScreen, false)
}

private val Wall = Brush.verticalGradient(0f to Color(0xFFEFB6C9), 0.4f to Color(0xFFDD90A8), 0.72f to Color(0xFF8A4668), 0.86f to Color(0xFF2C1746), 1f to Color(0xFF1B0D30))
private const val APART = 304f
private const val COLS = 5

/** One thing on its way: when it left, and which place it goes to. */
private class Flying(val n: Int, val kind: String, val start: Float)
private class Landed(val n: Int, val kind: String, val at: Float)

private fun noise(i: Int, n: Int): Float { val x = sin(i * 12.9898 + n * 78.233) * 43758.5; return (x - floor(x)).toFloat() }
private fun ease(t: Float) = t * t * t * (t * (6 * t - 15) + 10)
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
fun PairView(pose: PairPose) {
    val studio = LocalStudio.current
    val dark = LocalInk.current.dark
    val context = LocalContext.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tiles = remember { Tiles(ResourcesCompat.getFont(context, R.font.heebo_extrabold)) }
    val measurer = rememberTextMeasurer(24)

    // The last phone stays in the picture while it goes away.
    var id by remember { mutableStateOf(pose.old ?: "android") }
    if (pose.old != null && pose.old != id) id = pose.old
    val old = oldPhone(id)

    val here = !pose.away && pose.old != null
    val alpha by animateFloatAsState(if (here) 1f else 0f, tween(if (here) 280 else 150), label = "pair")
    val oldX by animateFloatAsState(if (!here) -60f else if (pose.alone) 330f else 0f, if (pose.alone) tween(420, easing = FutureMotion.EasingAccelerate) else FutureMotion.Springs.layer(0.1f), label = "old")
    val oldAlpha by animateFloatAsState(if (pose.alone) 0f else 1f, tween(300), label = "oldAlpha")
    val newX by animateFloatAsState(if (!here) -90f else if (pose.alone) 152f else 0f, if (pose.alone) spring(0.86f, 120f, 0.1f) else FutureMotion.Springs.layer(0.1f), label = "new")
    val zoom by animateFloatAsState(if (pose.alone) 0.72f else 0.86f, spring(0.86f, 120f, 0.0005f), label = "scale")
    val lift by animateFloatAsState(if (pose.alone) 88f else pose.lift.toFloat(), spring(0.86f, 120f, 0.1f), label = "lift")
    val newShadow by animateFloatAsState(if (pose.alone) 0f else 1f, tween(250), label = "shadow")
    val faded by animateFloatAsState(if (pose.faded) 0.45f else 1f, tween(400), label = "faded")

    val clock = rememberClock(alpha > 0f)
    val linkSince = remember(pose.link, pose.oldShows, here) { Snapshot.withoutReadObservation { clock.floatValue } }
    val cable = remember { Animatable(0f) }
    LaunchedEffect(pose.link, here) { if (pose.link == Link.CABLE && here) cable.animateTo(1f, tween(700, 100)) else cable.snapTo(0f) }

    // What flies, and what has landed. Kept while the phones stay, so that what arrived stays on the display.
    val flying = remember { ArrayList<Flying>() }
    val landed = remember { HashMap<Int, Landed>() }
    var sent by remember { mutableFloatStateOf(0f) }
    val moving by rememberUpdatedState(pose.moving)
    LaunchedEffect(pose.moving != null, pose.alone) {
        if (pose.moving == null) {
            // What was still on its way is there too, and a new start begins with an empty display.
            if (pose.alone) flying.forEach { landed[it.n % (COLS * ROWS)] = Landed(it.n, it.kind, 0f) } else { landed.clear(); sent = 0f }
            flying.clear()
            return@LaunchedEffect
        }
        var last = 0f
        while (true) withFrameNanos {
            val now = clock.floatValue
            val m = moving
            if (m != null && m.busy && now - last > 0.11f) {
                last = now
                flying += Flying(sent.toInt(), m.kind, now)
                sent += 1f
            }
            val done = flying.filter { now - it.start >= flight(it.n) }
            done.forEach { landed[it.n % (COLS * ROWS)] = Landed(it.n, it.kind, now) }
            flying.removeAll(done.toSet())
        }
    }

    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            this.alpha = alpha * faded
            translationY = -lift.u.toPx()
            scaleX = zoom; scaleY = zoom
        },
    ) {
        if (alpha <= 0f) return@Canvas
        val k = size.width / 640f
        val now = clock.floatValue
        val oldAt = (if (rtl) APART else 0f) + oldX * (if (rtl) 1 else -1)
        val newAt = (if (rtl) -APART else 0f) + newX * (if (rtl) 1 else -1)
        scale(k, k, Offset.Zero) {
            val shadow = if (dark) Color(0x99000000) else Color(0x44202430)
            // The old phone
            translate(oldAt) {
                ground(168f, if (old.keys) 82f else 112f, shadow, oldAlpha)
                picture(studio.image(old.image), old.place, oldAlpha)
                val m = pose.moving
                if (!old.keys && oldAlpha > 0f) {
                    if (m != null) onDisplay(old.screen) {
                        drawRect(Color(0xFFF3F3F5))
                        grid(tiles, size.width, size.height) { i -> m.all[(sin(i * 7.13 + 2) * 97).let { kotlin.math.abs(it).toInt() } % m.all.size] }
                    } else if (pose.oldShows != Display.WALL) onDisplay(old.screen) { oldDisplay(pose.oldShows, measurer, tiles, now - linkSince) }
                }
            }
            // The new one
            translate(newAt) {
                ground(472f, 92f, shadow, newShadow)
                picture(studio.image(R.drawable.studio_pair_new), Art.pairNew, 1f)
                onDisplay(Art.pairNewScreen) {
                    if (pose.newShows == Display.WALL) drawRect(Wall) else newDisplay(pose.newShows, measurer)
                    if (landed.isNotEmpty()) {
                        val z = tileSize(size.width)
                        for ((slot, l) in landed) {
                            val age = (now - l.at).coerceAtLeast(0f)
                            val pop = 1f + 0.14f * kotlin.math.exp(-age * 9f) * kotlin.math.cos(age * 22f)
                            tile(tiles.of(l.kind, l.n), slotX(slot, z, size.width), slotY(slot, z), z, pop)
                        }
                    }
                }
            }
            // The cable, from port to port
            if (cable.value > 0f) {
                val c = Art.cable
                val w = c.w * cable.value
                clipRect(if (rtl) c.x + c.w - w else c.x, c.y, if (rtl) c.x + c.w else c.x + w, c.y + c.h) { picture(studio.image(R.drawable.studio_cable), c, 1f) }
            }
            if (!pose.alone) between(pose.link, now - linkSince, cable.value, rtl)
            // On the way
            if (flying.isNotEmpty()) {
                val o = old.screen; val n = Art.pairNewScreen
                val z = tileSize(n.w)
                for (f in flying) {
                    val t = ((now - f.start) / flight(f.n)).coerceIn(0f, 1f)
                    val w = ease(t) * 0.75f + t * 0.25f
                    val b = 4 * t * (1 - t)
                    val slot = f.n % (COLS * ROWS)
                    val x0 = o.x + oldAt + o.w * (0.12f + 0.7f * noise(f.n, 1)); val y0 = o.y + o.h * (0.2f + 0.6f * noise(f.n, 2))
                    val x1 = n.x + newAt + slotX(slot, z, n.w); val y1 = n.y + slotY(slot, z)
                    val x = mix(x0, x1, w); val y = mix(y0, y1, w) - (120 + 130 * noise(f.n, 3)) * b * 0.62f + (noise(f.n, 5) - 0.5f) * 70 * b
                    rotate((noise(f.n, 6) - 0.5f) * 26 * b, Offset(x + z / 2, y + z / 2)) { tile(tiles.of(f.kind, f.n), x, y, z, 1 + 1.7f * b, (t * 7).coerceAtMost(1f)) }
                }
            }
        }
    }
}

private fun flight(n: Int) = 0.82f + 0.3f * noise(n, 4)

// ---------- the pieces, in the pixels of the 640 by 960 screen ----------

private fun DrawScope.picture(image: ImageBitmap, p: Place, alpha: Float) = drawImage(
    image, dstOffset = IntOffset(p.x.roundToInt(), p.y.roundToInt()), dstSize = IntSize(p.w.roundToInt(), p.h.roundToInt()), alpha = alpha,
)

private fun DrawScope.ground(x: Float, w: Float, color: Color, alpha: Float) {
    if (alpha <= 0f) return
    val rx = w + 40; val ry = 52f
    scale(1f, ry / rx, Offset(x, 812f)) {
        drawCircle(Brush.radialGradient(0f to color, 0.48f to color.copy(alpha = color.alpha * 0.45f), 1f to Color.Transparent, center = Offset(x, 812f), radius = rx), rx, Offset(x, 812f), alpha)
    }
}

/** Draws inside a phone's display, with its own corner at 0,0. */
private fun DrawScope.onDisplay(p: Place, draw: DrawScope.() -> Unit) {
    val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset(p.x, p.y), Size(p.w, p.h)), CornerRadius(p.corner))) }
    clipPath(shape) {
        drawContext.canvas.save()
        val before = drawContext.size
        drawContext.canvas.translate(p.x, p.y)
        drawContext.size = Size(p.w, p.h)
        draw()
        drawContext.size = before
        drawContext.canvas.restore()
    }
}

private const val GAP = 6f
private fun tileSize(w: Float) = (w - GAP * (COLS + 1)) / COLS
private val ROWS = ((Art.pairNewScreen.h - 14) / (tileSize(Art.pairNewScreen.w) + GAP)).toInt()
private fun slotX(slot: Int, z: Float, w: Float) = w - GAP - z - (slot % COLS) * (z + GAP)
private fun slotY(slot: Int, z: Float) = 8 + GAP + (slot / COLS) * (z + GAP)

private fun DrawScope.tile(b: ImageBitmap, x: Float, y: Float, z: Float, grow: Float = 1f, alpha: Float = 1f) {
    val w = z * grow
    drawImage(b, dstOffset = IntOffset((x + (z - w) / 2).roundToInt(), (y + (z - w) / 2).roundToInt()), dstSize = IntSize(w.roundToInt(), w.roundToInt()), alpha = alpha)
}

private fun DrawScope.grid(tiles: Tiles, w: Float, h: Float, kind: (Int) -> String) {
    val z = tileSize(w)
    var i = 0
    var y = 8 + GAP
    while (y < h) { for (c in 0 until COLS) { tile(tiles.of(kind(i), i), slotX(c, z, w), y, z); i++ }; y += z + GAP }
}

/** Waves, dots or a pulse in the cable, always from the old phone to the new one. */
private fun DrawScope.between(link: Link, t: Float, cable: Float, rtl: Boolean) {
    val a = (t * 3 - 0.9f).coerceIn(0f, 1f)
    fun x(v: Float) = if (rtl) v else 640 - v
    when (link) {
        Link.WIFI -> for (i in 0 until 4) {
            val u = (t * 0.62f + i / 4f) % 1f
            val r = 16 + u * 74
            drawArc(
                Red, if (rtl) 180 - 35.5f else -35.5f, 71f, false, Offset(x(366f) - r, 420 - r), Size(2 * r, 2 * r),
                alpha = sin(u * PI).toFloat() * 0.95f * a, style = Stroke(7f, cap = StrokeCap.Round),
            )
        }
        Link.DOTS -> for (i in 0 until 7) {
            val u = (t * 0.5f + i / 7f) % 1f
            drawCircle(Red, 6.5f, Offset(x(mix(350f, 276f, u)), 420f), alpha = sin(u * PI).toFloat() * a)
        }
        Link.CABLE -> if (cable >= 1f) for (i in 0 until 3) {
            val u = (t * 0.55f + i / 3f) % 1f
            val p = cablePoint(u)
            drawCircle(Red, 6f, Offset(x(p.x), p.y), alpha = (sin(u * PI) * 2.2).toFloat().coerceIn(0f, 1f))
        }
        Link.NONE -> Unit
    }
}

/** The cable's own line (the same curve it was rendered from), from the old phone on the right. */
private fun cablePoint(u: Float): Offset {
    val k = 3.229f
    val first = u < 0.5f
    val t = if (first) u * 2 else u * 2 - 1
    val px = if (first) floatArrayOf(-47f, -47f, -30f, 0f) else floatArrayOf(0f, 30f, 47f, 47f)
    val pz = if (first) floatArrayOf(17f, -2f, 2f, 2f) else floatArrayOf(2f, 2f, -2f, 17f)
    val w = floatArrayOf((1 - t) * (1 - t) * (1 - t), 3 * (1 - t) * (1 - t) * t, 3 * (1 - t) * t * t, t * t * t)
    var x = 0f; var z = 0f
    for (i in 0..3) { x += w[i] * px[i]; z += w[i] * pz[i] }
    return Offset(320 - x * k, 480 + (100 - z) * k + (1 - kotlin.math.abs(2 * u - 1)) * 9)
}

private fun DrawScope.line(m: TextMeasurer, text: String, size: Float, y: Float, color: Color, weight: FontWeight = FontWeight.Bold) {
    val r = m.measure(text, words(10, weight, color).copy(fontSize = size.toSp()), maxLines = 1, softWrap = false)
    val fit = ((this.size.width - 16) / r.size.width).coerceAtMost(1f)
    val at = Offset((this.size.width - r.size.width) / 2, y)
    scale(fit, fit, Offset(this.size.width / 2, y + r.size.height / 2)) { drawText(r, topLeft = at) }
}

private fun DrawScope.pill(m: TextMeasurer, text: String, y: Float) {
    val w = 92f
    drawRoundRect(Color(0xFF121214), Offset((size.width - w) / 2, y), Size(w, 34f), CornerRadius(17f))
    line(m, text, 18f, y + 6f, Color.White)
}

/** The new phone shows the same question that the real one will. */
private fun DrawScope.newDisplay(what: Display, m: TextMeasurer) {
    drawRect(Color(0xFFF6F6F8))
    when (what) {
        Display.NUMBER -> { line(m, "482 157", 34f, 76f, Color(0xFF121214), FontWeight.ExtraBold); pill(m, s("אישור"), 132f) }
        Display.ACCEPT -> { line(m, s("איש קשר"), 23f, 84f, Color(0xFF121214)); pill(m, s("לקבל"), 128f) }
        else -> Unit
    }
}

private fun DrawScope.oldDisplay(what: Display, m: TextMeasurer, tiles: Tiles, t: Float) {
    drawRect(Color(0xFFF6F6F8))
    val w = size.width
    when (what) {
        // The app in its store: our own mark, and it fills up.
        Display.STORE -> {
            val z = 96f; val x = (w - z) / 2; val y = size.height * 0.27f
            drawRoundRect(Color(0xFF0B0B0C), Offset(x, y), Size(z, z), CornerRadius(24f))
            transferMark(Offset(x + z / 2, y + z / 2), z)
            line(m, "Future Transfer", 22f, y + z + 18, Color(0xFF121214))
            val p = ((t - 0.7f) / 1.6f).coerceIn(0f, 1f)
            val bar = w - 70
            drawRoundRect(Color(0xFFDADADF), Offset(35f, y + z + 66), Size(bar, 8f), CornerRadius(4f))
            drawRoundRect(Color(0xFF121214), Offset(35f, y + z + 66), Size(bar * ease(p), 8f), CornerRadius(4f))
        }
        // The app's own list, with everything on.
        Display.CHOICES -> {
            val g = 10f; val z = (w - 3 * g) / 2
            listOf(Kinds.CONTACTS, Kinds.PHOTOS, Kinds.SMS, Kinds.MUSIC, Kinds.CALENDAR, Kinds.SETTINGS).forEachIndexed { i, kind ->
                val x = g + (1 - i % 2) * (z + g); val y = 46 + (i / 2) * (z + g)
                val on = ((t - 0.35f - i * 0.13f) * 7).coerceIn(0f, 1f)
                drawRoundRect(androidx.compose.ui.graphics.lerp(Color(0xFFE4E4E9), Color(0xFF121214), on), Offset(x, y), Size(z, z), CornerRadius(18f))
                tile(tiles.of(kind, i + 3), x + z * 0.28f, y + z * 0.28f, z * 0.44f, 0.9f + 0.1f * on, 0.5f + 0.5f * on)
            }
        }
        else -> Unit
    }
}

/** The icon of Future Transfer, as people will see it in the store. */
private fun DrawScope.transferMark(c: Offset, z: Float) {
    val k = z / 72f
    translate(c.x - 54 * k, c.y - 54 * k) {
        scale(k, k, Offset.Zero) {
            val st = Stroke(4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(PhoneMark, Color.White, style = st)
            drawPath(ArrowMark, Red, style = st)
        }
    }
}

private val PhoneMark = PathParser().parsePathString("M33 38.5a4.5 4.5 0 0 1 4.5 -4.5h12a4.5 4.5 0 0 1 4.5 4.5M33 38.5v31a4.5 4.5 0 0 0 4.5 4.5h12a4.5 4.5 0 0 0 4.5 -4.5").toPath()
private val ArrowMark = PathParser().parsePathString("M44 54h31M66 45l9 9l-9 9").toPath()
