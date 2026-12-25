package com.future.setup.ui

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.future.setup.R
import com.future.sharednav.theme.FutureMotion
import com.future.sharednav.theme.ThemeClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The setup is drawn in the pixels of the phone's screen, 640 by 960: `56.u` is 56 of them. */
val Int.u: Dp get() = (this / 2f).dp
val Float.u: Dp get() = (this / 2f).dp

val Heebo = FontFamily(
    Font(R.font.heebo_medium, FontWeight.Medium),
    Font(R.font.heebo_bold, FontWeight.Bold),
    Font(R.font.heebo_extrabold, FontWeight.ExtraBold),
)

/** Red is only for light and for what moves between the phones. */
val Red = Color(0xFFFF3434)
private val InkLight = Color(0xFF121214)

class Ink(val dark: Boolean) {
    val text = if (dark) Color.White else InkLight
    val muted = if (dark) Color.White.copy(alpha = 0.66f) else InkLight.copy(alpha = 0.64f)
    /** The words on a filled button. */
    val onText = if (dark) Color.Black else Color.White
    val alert = if (dark) Color(0xFFFF6B6B) else Color(0xFFD32F2F)
}
val LocalInk = compositionLocalOf { Ink(false) }

/** The person's own text size, for the small print. The titles are far above it anyway. */
val LocalTextScale = compositionLocalOf { 1f }

// ---------- keys ----------

/** The phone has keys and no touch. They go to the newest scene on the screen, wherever the focus is. */
class Keys {
    private val handlers = ArrayList<State<(Int) -> Boolean>>()
    /** Shut while one scene leaves and the next one comes. */
    var open = true
    private var taken = -1

    fun add(h: State<(Int) -> Boolean>) { handlers += h }
    fun remove(h: State<(Int) -> Boolean>) { handlers -= h }

    fun dispatch(e: KeyEvent): Boolean {
        val code = when (e.keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> OK
            else -> e.keyCode
        }
        if (code !in ALL) return false
        if (e.action == KeyEvent.ACTION_UP) return (taken == code).also { taken = -1 }
        if (e.action != KeyEvent.ACTION_DOWN) return false
        // Holding OK is one press. Holding an arrow goes on walking.
        if (code == OK && e.repeatCount > 0) return taken == code
        if (!open) { taken = code; return true }
        val used = handlers.lastOrNull()?.value?.invoke(code) ?: false
        if (used) taken = code
        return used
    }

    companion object {
        const val OK = KeyEvent.KEYCODE_DPAD_CENTER
        const val UP = KeyEvent.KEYCODE_DPAD_UP
        const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
        const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
        const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
        private val ALL = setOf(OK, UP, DOWN, LEFT, RIGHT)
    }
}
val LocalKeys = staticCompositionLocalOf { Keys() }

@Composable
fun OnKeys(handler: (Int) -> Boolean) {
    val keys = LocalKeys.current
    val latest = rememberUpdatedState(handler)
    DisposableEffect(keys) { keys.add(latest); onDispose { keys.remove(latest) } }
}

/** The arrow that goes on: left where people read from the right. */
@Composable
fun forward(): Int = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Keys.LEFT else Keys.RIGHT

@Composable
fun back(): Int = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Keys.RIGHT else Keys.LEFT

// ---------- the screen ----------

/** Fits the 640 by 960 drawing to the screen, whatever its density, and sets the ink for the light in the room. */
@Composable
fun Stage(studio: Studio, keys: Keys, content: @Composable BoxScope.() -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val context = LocalContext.current
    val scale = remember { ThemeClient.getFontSizeMultiplier(context) }
    val scope = rememberCoroutineScope()
    remember(studio) { studio.scope = scope; true }
    val density = if (window.width > 0) Density(window.width / 320f, 1f) else LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides density, LocalStudio provides studio, LocalKeys provides keys,
        LocalInk provides Ink(studio.dark), LocalTextScale provides scale,
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Box(Modifier.requiredSize(640.u, 960.u)) {
                StudioView(studio)
                content()
            }
        }
    }
}

/** How far the scene is on its way out, 0 to 1. */
private val LocalExit = staticCompositionLocalOf<() -> Float> { { 0f } }

/** One scene at a time: the words of the old one leave, and then the new one comes in piece by piece. */
@Composable
fun <T> Scenes(target: T, id: (T) -> Any = { it as Any }, content: @Composable (T) -> Unit) {
    var shown by remember { mutableStateOf(target) }
    val exit = remember { Animatable(0f) }
    val keys = LocalKeys.current
    val same = id(target) == id(shown)
    LaunchedEffect(id(target)) {
        if (id(target) != id(shown)) {
            keys.open = false
            exit.animateTo(1f, tween(110, easing = Linear))
            shown = target
        }
        exit.snapTo(0f)
        // The scene is up, but not every piece of it yet: a double press shouldn't answer a question nobody read.
        delay(120)
        keys.open = true
    }
    DisposableEffect(Unit) { onDispose { keys.open = true } }
    val value = if (same) target else shown
    // A scene inside a scene leaves with the one around it too.
    val around = LocalExit.current
    val out = remember(around) { { maxOf(around(), exit.value) } }
    key(id(value)) { CompositionLocalProvider(LocalExit provides out) { content(value) } }
}

/** Comes up into place with the system's own spring, and leaves with its scene. */
@Composable
fun Modifier.arrive(after: Int = 0, dy: Int = 34, dx: Int = 0, scale: Float = 1f, rest: Float = 1f): Modifier {
    val way = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }
    val exit = LocalExit.current
    LaunchedEffect(Unit) {
        delay(after.toLong())
        launch { way.animateTo(0f, FutureMotion.Springs.layer(0.001f)) }
        alpha.animateTo(1f, tween(240, easing = FutureMotion.EasingStandard))
    }
    return graphicsLayer {
        val out = exit()
        this.alpha = (alpha.value * (1f - out) * rest).coerceIn(0f, 1f)
        translationY = (way.value * dy.u.toPx()) - out * 18.u.toPx()
        translationX = way.value * dx.u.toPx()
        val s = 1f - (1f - scale) * way.value
        scaleX = s; scaleY = s
    }
}

/** The same words in the same place, one after the other: the old ones slide out and the new ones slide in. */
@Composable
fun <T> Swap(target: T, dir: Int, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    var shown by remember { mutableStateOf(target) }
    val x = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    // The way on is to the left in Hebrew, and the words follow it.
    val d = if (LocalLayoutDirection.current == LayoutDirection.Rtl) dir else -dir
    LaunchedEffect(target) {
        if (target == shown) { alpha.snapTo(1f); return@LaunchedEffect }
        launch { x.animateTo(d * 60f, tween(90, easing = FutureMotion.EasingAccelerate)) }
        alpha.animateTo(0f, tween(90, easing = Linear))
        shown = target
        x.snapTo(d * -70f)
        launch { x.animateTo(0f, FutureMotion.Springs.layer(0.1f)) }
        alpha.animateTo(1f, tween(160, easing = FutureMotion.EasingStandard))
    }
    Box(modifier.graphicsLayer { translationX = x.value.u.toPx(); this.alpha = alpha.value }) { content(shown) }
}

// ---------- words ----------

private val Centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

fun words(size: Int, weight: FontWeight, color: Color, height: Float = 1.12f, spacing: Float = 0f) = TextStyle(
    fontFamily = Heebo, fontWeight = weight, fontSize = size.toSp(), color = color, lineHeight = height.em, letterSpacing = spacing.em,
    textAlign = TextAlign.Center, platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = Centered,
)

private fun Int.toSp(): TextUnit = (this / 2f).sp

/** Words that get smaller before they get cut: other languages need more room than Hebrew. */
@Composable
fun Words(text: String, size: Int, weight: FontWeight, modifier: Modifier = Modifier, color: Color = LocalInk.current.text, lines: Int = 1, height: Float = 1.12f, spacing: Float = 0f, smallest: Int = size / 2) =
    BasicText(
        text, modifier.fillMaxWidth(), style = words(size, weight, color, height, spacing), maxLines = lines, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(smallest.toSp(), size.toSp(), 1.sp),
    )

@Composable
fun BoxScope.At(top: Int, modifier: Modifier = Modifier, side: Int = 40, content: @Composable () -> Unit) =
    Box(Modifier.align(Alignment.TopCenter).offset(y = top.u).fillMaxWidth().padding(horizontal = side.u).then(modifier), contentAlignment = Alignment.TopCenter) { content() }

/** The question at the top of a scene. */
@Composable
fun BoxScope.Title(text: String, top: Int = 84, size: Int = 56, after: Int = 0) =
    At(top, Modifier.arrive(after)) { Words(text, size, FontWeight.Bold, Modifier.heightIn(max = (size * 1.2f).u), spacing = -0.01f) }

@Composable
fun Small(text: String, modifier: Modifier = Modifier, lines: Int = 2, color: Color = LocalInk.current.muted, size: Int = 31) {
    val s = (size * LocalTextScale.current).toInt()
    Words(text, s, FontWeight.Medium, modifier, color, lines, 1.32f, smallest = minOf(s, 24))
}

/** A big name and a line under it: the answer that OK will give. */
@Composable
fun Answer(name: String, note: String?, size: Int = 66, lines: Int = 2) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Words(name, size, FontWeight.ExtraBold, spacing = -0.02f, height = 1.1f)
    if (note != null) Small(note, Modifier.padding(top = 6.u), lines)
}

// ---------- controls ----------

/** Dots for how many answers there are, and which one is up. */
@Composable
fun BoxScope.Dots(count: Int, at: Int, top: Int = 898) {
    val ink = LocalInk.current.text
    At(top, Modifier.arrive(280)) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
            repeat(count) { i ->
                val on by animateFloatAsState(if (i == at) 1f else 0f, tween(200, easing = FutureMotion.EasingStandard), label = "dot")
                Box(Modifier.size(12.u).graphicsLayer { alpha = 0.22f + 0.78f * on; val s = 1f + 0.25f * on; scaleX = s; scaleY = s }.background(ink, RoundedCornerShape(50)))
            }
        }
    }
}

enum class Side { START, END, UP, DOWN }

/** A thin arrow that says which key goes on. [pressed] grows by one with every press, and gives it a small push. */
@Composable
fun BoxScope.Arrow(side: Side, visible: Boolean, x: Int, y: Int, pressed: Int = 0) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val left = if (side == Side.START) !rtl else rtl
    val ink = LocalInk.current.text
    val alpha by animateFloatAsState(if (visible) 0.8f else 0f, tween(140), label = "arrow")
    val push = remember { Animatable(0f) }
    LaunchedEffect(pressed) { if (pressed > 0) { push.animateTo(1f, tween(70)); push.animateTo(0f, FutureMotion.Springs.lift(0.01f)) } }
    // x is from the starting edge. An arrow points outwards, to the way it goes.
    Canvas(
        Modifier.align(Alignment.TopStart).offset(x.u, y.u).size(40.u).arrive(200, 0).graphicsLayer {
            this.alpha = alpha
            val p = push.value * 10.u.toPx()
            when (side) {
                Side.UP -> translationY = -p
                Side.DOWN -> translationY = p
                else -> translationX = if (left) -p else p
            }
        },
    ) {
        val k = size.width / 40f
        fun p(vararg v: Float) = Path().apply { moveTo(v[0] * k, v[1] * k); lineTo(v[2] * k, v[3] * k); lineTo(v[4] * k, v[5] * k) }
        val path = when (side) {
            Side.UP -> p(6f, 26f, 20f, 12f, 34f, 26f)
            Side.DOWN -> p(6f, 14f, 20f, 28f, 34f, 14f)
            else -> if (left) p(26f, 6f, 14f, 20f, 26f, 34f) else p(14f, 6f, 26f, 20f, 14f, 34f)
        }
        drawPath(path, ink, style = Stroke(3.4f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

class Button(val text: String, val onClick: () -> Unit)

/** One or two answers at the bottom. The one that OK presses is filled and has the ring around it. */
@Composable
fun BoxScope.Buttons(buttons: List<Button>, top: Int = 812, after: Int = 350, onOther: (Int) -> Boolean = { false }) {
    var at by remember(buttons.size) { mutableStateOf(0) }
    val on = forward(); val off = back()
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    OnKeys { k ->
        when (k) {
            on -> { if (at < buttons.lastIndex) at++; true }
            off -> { if (at > 0) at--; true }
            Keys.OK -> {
                scope.launch { press.animateTo(1f, FutureMotion.pressDownSpec); press.animateTo(0f, FutureMotion.Springs.press(0.01f)) }
                buttons[at.coerceAtMost(buttons.lastIndex)].onClick()
                true
            }
            else -> onOther(k)
        }
    }
    At(top, Modifier.arrive(after), side = 28) {
        Row(horizontalArrangement = Arrangement.spacedBy(28.u), verticalAlignment = Alignment.CenterVertically) {
            buttons.forEachIndexed { i, b -> Pill(b.text, i == at, if (buttons.size == 1) 300 else 266) { if (i == at) press.value else 0f } }
        }
    }
}

@Composable
private fun Pill(text: String, focused: Boolean, width: Int, press: () -> Float) {
    val ink = LocalInk.current
    val f by animateFloatAsState(if (focused) 1f else 0f, tween(FutureMotion.DurationFocus, easing = FutureMotion.EasingStandard), label = "pill")
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.graphicsLayer { val s = (0.97f + 0.03f * f) * (1f - (1f - FutureMotion.PressScale) * press()); scaleX = s; scaleY = s }
            .semantics(mergeDescendants = true) { role = Role.Button; selected = focused },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size((width + 16).u, 104.u).graphicsLayer { alpha = f }.border(3.u, ink.text, shape))
        Box(Modifier.size(width.u, 88.u).graphicsLayer { alpha = 0.1f + 0.9f * f }.background(ink.text, shape))
        BasicText(
            text, Modifier.widthIn(max = (width - 40).u), style = words(34, FontWeight.Bold, androidx.compose.ui.graphics.lerp(ink.text, ink.onText, f)), maxLines = 1,
            autoSize = TextAutoSize.StepBased(10.sp, 17.sp, 0.5.sp),
        )
    }
}

/** Codes, numbers and names of networks read from the left in every language. */
@Composable
fun FromLeft(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

fun Offset.lerpTo(o: Offset, t: Float) = Offset(x + (o.x - x) * t, y + (o.y - y) * t)

@Composable
fun Gap(h: Int) = Box(Modifier.height(h.u))
