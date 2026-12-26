package com.future.setup.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.future.setup.R
import com.future.sharednav.theme.FutureMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * The room the whole setup happens in: a photo studio, rendered in 3D ahead of time (Art.kt). One picture is
 * up at a time. The next one fades in, or its light opens from a point, like from the key that was pressed.
 */
@Stable
class Studio(val context: Context) {
    /** Lives as long as the room, so a light that started to open goes on when the scene that asked for it is gone. */
    lateinit var scope: kotlinx.coroutines.CoroutineScope

    sealed interface Picture
    enum class Still(val res: Int, val dark: Boolean) : Picture {
        LIGHT(R.drawable.studio_bg_light, false), DARK(R.drawable.studio_bg_dark, true),
        /** The phone itself, standing in the room. */
        PHONE_LIGHT(R.drawable.studio_look_light, false), PHONE_DARK(R.drawable.studio_look_dark, true),
    }

    var base by mutableStateOf<Picture?>(null)
        private set
    var top by mutableStateOf<Picture?>(null)
        private set
    /** Where the light opens from, or null for a fade. */
    var from by mutableStateOf<Offset?>(null)
        private set
    val progress = Animatable(1f)
    /** The glow around the middle key, over the first picture. */
    var glow by mutableFloatStateOf(0f)
    /** What the words on the screen are drawn for. */
    var dark by mutableStateOf(true)

    private val stills = ConcurrentHashMap<Int, ImageBitmap>()
    fun image(res: Int): ImageBitmap = stills.getOrPut(res) {
        BitmapFactory.decodeResource(context.resources, res, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap()
    }

    /** Reads the pictures of the room before they're asked for: reading one while a scene comes in would hold it. */
    fun warmUp() {
        for (r in listOf(
            R.drawable.studio_glow, R.drawable.studio_bg_light, R.drawable.studio_pair_new, R.drawable.studio_pair_android, R.drawable.studio_pair_iphone,
            R.drawable.studio_pair_nokia, R.drawable.studio_pair_navi, R.drawable.studio_look_light, R.drawable.studio_look_dark, R.drawable.studio_bg_dark,
        )) image(r)
    }

    fun set(p: Picture) { base = p; top = null; if (p is Still) dark = p.dark }

    suspend fun fade(p: Picture, ms: Int = 320) = change(p, null, tween(ms, easing = FutureMotion.EasingStandard))

    /** The light opens from [at] and carries the new picture with it. */
    suspend fun open(p: Picture, at: Offset, ms: Int = 620) = change(p, at, tween(ms, easing = Opening))

    private suspend fun change(p: Picture, at: Offset?, spec: androidx.compose.animation.core.TweenSpec<Float>) {
        if (top == null && base == p) return
        // Someone who presses quickly gets the last picture they asked for, from where the light stands now.
        top?.let { base = it }
        progress.snapTo(0f)
        from = at
        top = p
        progress.animateTo(1f, spec)
        base = p
        top = null
    }

    companion object { private val Opening = androidx.compose.animation.core.CubicBezierEasing(0.45f, 0.02f, 0.2f, 1f) }
}

val LocalStudio = staticCompositionLocalOf<Studio> { error("no studio") }

/**
 * A short film made of pictures (assets/studio), 25 a second. They're read a few ahead and in the background,
 * and one that isn't ready in time is skipped, so the time stays right also on a slow processor.
 */
@Stable
class Film(private val context: Context, private val name: String, private val count: Int) : Studio.Picture {
    var frame by mutableStateOf<Bitmap?>(null)
        private set
    private val ready = ConcurrentHashMap<Int, Bitmap>()
    /** Pictures that are off the screen lend their memory to the next ones, so the film doesn't leave work for the garbage collector. */
    private val spare = java.util.concurrent.ConcurrentLinkedQueue<Bitmap>()
    private val leaving = ArrayDeque<Bitmap>()
    private val reads = java.util.concurrent.atomic.AtomicInteger()
    private val readNanos = java.util.concurrent.atomic.AtomicLong()

    private fun read(i: Int): Bitmap? {
        val start = System.nanoTime()
        fun decode(into: Bitmap?) = runCatching {
            context.assets.open("studio/${name}_%02d.jpg".format(java.util.Locale.ROOT, i)).use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = true; inBitmap = into })
            }
        }.getOrNull()
        val used = spare.poll()
        return (used?.let(::decode) ?: decode(null)).also { reads.incrementAndGet(); readNanos.addAndGet(System.nanoTime() - start) }
    }

    private fun show(b: Bitmap) {
        val old = frame
        if (old === b) return
        frame = b
        if (old == null) return
        leaving.addLast(old)
        // The one that was just replaced may still be on its way to the screen.
        while (leaving.size > 2) spare.offer(leaving.removeFirst())
    }

    /** Puts the first picture up and reads the next ones. */
    suspend fun prepare(first: Int = 0) = withContext(Dispatchers.Default) {
        for (i in first until min(first + AHEAD, count)) if (!ready.containsKey(i)) read(i)?.let { ready[i] = it }
        if (frame == null) frame = ready.remove(first)
    }

    suspend fun play(from: Int = 0, to: Int = count - 1, ms: Int) = coroutineScope {
        var now = from
        val reader = launch(Dispatchers.Default) {
            var i = from
            while (isActive && i <= to) {
                if (i < now) { i = now; continue }
                if (i > now + AHEAD) { delay(6); continue }
                if (!ready.containsKey(i)) read(i)?.let { ready[i] = it }
                i++
            }
        }
        var start = 0L
        val shown = HashSet<Int>()
        while (true) {
            val t = withFrameNanos { if (start == 0L) start = it; ((it - start) / 1_000_000f / ms).coerceIn(0f, 1f) }
            now = from + ((to - from) * t + 0.5f).toInt()
            // The newest one that is ready and isn't ahead of its time.
            val best = ready.keys.filter { it in from..now }.maxOrNull()
            if (best != null) {
                shown += best
                ready.remove(best)?.let(::show)
                ready.keys.filter { it < best }.forEach { i -> ready.remove(i)?.let(spare::offer) }
            }
            if (t >= 1f && (to in shown || !reader.isActive)) break
        }
        reader.cancel()
        // What a phone's own processor made of it, for whoever tests it with a cable.
        val n = reads.get().coerceAtLeast(1)
        android.util.Log.i("Setup", "film $name $from-$to: showed ${shown.size} of ${to - from + 1}, ${readNanos.get() / n / 100_000 / 10f} ms to read a picture")
    }

    private companion object { const val AHEAD = 8 }
}

/** Draws [bitmap] over the whole 640 by 960 screen. */
private fun DrawScope.full(bitmap: ImageBitmap, alpha: Float = 1f, blend: BlendMode = BlendMode.SrcOver) =
    drawImage(bitmap, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = alpha, blendMode = blend)

@Composable
fun StudioView(studio: Studio, modifier: Modifier = Modifier) {
    val paint = androidx.compose.runtime.remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    Canvas(modifier.fillMaxSize()) {
        fun bitmap(p: Studio.Picture?): ImageBitmap? = when (p) {
            is Studio.Still -> studio.image(p.res)
            is Film -> p.frame?.asImageBitmap()
            null -> null
        }
        drawRect(Color.Black)
        bitmap(studio.base)?.let { full(it) }
        if (studio.base is Film && studio.glow > 0f) full(studio.image(R.drawable.studio_glow), studio.glow.coerceIn(0f, 1f), BlendMode.Screen)
        val next = bitmap(studio.top) ?: return@Canvas
        val p = studio.progress.value
        val at = studio.from
        if (at == null) full(next, p) else if (p > 0f) {
            val k = size.width / 640f
            val r = (p * 1330f * k).coerceAtLeast(1f)
            val soft = 170f * k * min(1f, p * 3)
            // One paint that holds both the picture and its round, soft edge: no second layer to blend.
            val m = android.graphics.Matrix().apply { setScale(size.width / next.width, size.height / next.height) }
            val picture = BitmapShader(next.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
            val hole = RadialGradient(
                at.x * k, at.y * k, r, intArrayOf(android.graphics.Color.BLACK, android.graphics.Color.BLACK, 0),
                floatArrayOf(0f, ((r - soft) / r).coerceIn(0f, 0.999f), 1f), Shader.TileMode.CLAMP,
            )
            paint.shader = ComposeShader(picture, hole, PorterDuff.Mode.DST_IN)
            drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
        }
    }
}

/** A steady clock for things that never stop, like waves between two phones. In seconds. */
@Composable
fun rememberClock(running: Boolean = true): androidx.compose.runtime.FloatState {
    val t = androidx.compose.runtime.remember { mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val start = withFrameNanos { it } - (t.floatValue * 1e9f).toLong()
        while (true) withFrameNanos { t.floatValue = (it - start) / 1e9f }
    }
    return t
}

internal val Linear = LinearEasing
