package com.future.setup.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.future.setup.s
import com.future.sharednav.theme.FutureMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

/** The middle key on the first picture. The light opens from it. */
private val MiddleKey = Offset(320f, 540f)
private val PhoneScreen = Offset(320f, 340f)

/** Each language in its own words: whoever needs it can't read the others. */
class Language(val tag: String, val name: String, val hello: String, val press: String, val choose: String, val rtl: Boolean)

val LANGUAGES = listOf(
    Language("he-IL", "עברית", "שלום", "לחצו על המקש האמצעי", "בחרו שפה", true),
    Language("en-US", "English", "Hello", "Press the middle key", "Choose a language", false),
    Language("ar-SA", "العربية", "مرحبًا", "اضغطوا على الزر الأوسط", "اختاروا اللغة", true),
    Language("ru-RU", "Русский", "Привет", "Нажмите среднюю кнопку", "Выберите язык", false),
)

/** The phone wakes up: light passes over its keys, and the middle one starts to glow. */
@Composable
fun Hello(film: Film, onLeave: (() -> Unit)?, onNext: () -> Unit) {
    val studio = LocalStudio.current
    var word by remember { mutableIntStateOf(-1) }
    var gone by remember { mutableStateOf(false) }
    val clock = rememberClock(!gone)
    var glowing by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        studio.set(film)
        studio.dark = true
        launch { delay(1350); word = 0; while (true) { delay(2900); word = (word + 1) % LANGUAGES.size } }
        film.prepare()
        film.play(0, GLOW_FROM - 1, 2300)
        glowing = clock.floatValue
        film.prepare(GLOW_FROM)
    }
    LaunchedEffect(clock) {
        while (true) androidx.compose.runtime.withFrameNanos {
            if (glowing > 0f && !gone) {
                val t = clock.floatValue - glowing
                studio.glow = (t / 0.8f).coerceIn(0f, 1f) * (0.66f + 0.34f * sin(t * 2.6f))
            }
        }
    }
    OnKeys { k ->
        if (k == Keys.OK && !gone && word >= 0) {
            gone = true
            studio.scope.launch {
                studio.glow = 1f
                film.play(GLOW_FROM, FILM - 1, 160)
                studio.dark = false
                launch { delay(140); onNext() }
                try { studio.open(Studio.Still.LIGHT, MiddleKey) } finally { studio.glow = 0f }
            }
        }
        true
    }
    // On a new phone there's nowhere to go back to.
    BackHandler { if (!gone) onLeave?.invoke() }
    Box(Modifier.fillMaxSize()) {
        LANGUAGES.forEachIndexed { i, l -> HelloWord(l, i == word && !gone) }
    }
}

const val FILM = 53
private const val GLOW_FROM = 47

@Composable
private fun BoxScope.HelloWord(l: Language, on: Boolean) {
    val y = remember { Animatable(46f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(on) {
        if (on) {
            delay(240)
            y.snapTo(46f)
            launch { y.animateTo(0f, spring(0.86f, 120f, 0.1f)) }
            alpha.animateTo(1f, tween(450, easing = FutureMotion.EasingStandard))
        } else if (alpha.value > 0f) {
            launch { y.animateTo(-34f, tween(240, easing = FutureMotion.EasingAccelerate)) }
            alpha.animateTo(0f, tween(200))
        }
    }
    if (!on && alpha.value == 0f && !alpha.isRunning) return
    val move = Modifier.graphicsLayer { translationY = y.value.u.toPx(); this.alpha = alpha.value }
    // A long word stays between the bright edges of the phone in the picture.
    val size = if (l.tag == "ru-RU") 128 else 164
    At(168 + (164 - size) / 2, move, side = 20) { Words(l.hello, size, FontWeight.ExtraBold, color = Color.White, height = 1.1f, spacing = -0.03f) }
    At(386, Modifier.graphicsLayer { this.alpha = alpha.value }) { Small(l.press, color = Color.White.copy(alpha = 0.72f)) }
}

/** The languages stand one above the other, and the one in the middle is the answer. */
@Composable
fun LanguageScene(first: Int, onPick: (Language) -> Unit) {
    var at by remember { mutableIntStateOf(first.coerceIn(LANGUAGES.indices)) }
    var up by remember { mutableIntStateOf(0) }
    var down by remember { mutableIntStateOf(0) }
    Backdrop(Studio.Still.LIGHT)
    OnKeys { k ->
        when (k) {
            Keys.DOWN -> { if (at < LANGUAGES.lastIndex) { at++; down++ }; true }
            Keys.UP -> { if (at > 0) { at--; up++ }; true }
            Keys.OK -> { onPick(LANGUAGES[at]); true }
            else -> true
        }
    }
    Box(Modifier.fillMaxSize()) {
        At(106, Modifier.arrive(150)) { Small(LANGUAGES[at].choose, size = 34) }
        LANGUAGES.forEachIndexed { i, l -> WheelRow(l.name, i - at, 430, 132, 104) }
        Arrow(Side.UP, at > 0, 300, 190, up)
        Arrow(Side.DOWN, at < LANGUAGES.lastIndex, 300, 846, down)
    }
}

/** A row of a standing list, [d] places from the one that is chosen. */
@Composable
fun BoxScope.WheelRow(text: String, d: Int, top: Int, step: Int, size: Int) {
    val spec = FutureMotion.Springs.layer(0.001f)
    val y by animateFloatAsState(d * step + (if (d == 0) 0f else if (d > 0) 8f else -8f), FutureMotion.Springs.layer(0.1f), label = "y")
    val s by animateFloatAsState(if (d == 0) 1f else 0.54f, spec, label = "s")
    val alpha by animateFloatAsState(when (abs(d)) { 0 -> 1f; 1 -> 0.34f; 2 -> 0.12f; else -> 0f }, spec, label = "a")
    At(top, Modifier.arrive(50 * abs(d), 70).graphicsLayer { translationY = y.u.toPx(); scaleX = s; scaleY = s; this.alpha = alpha.coerceIn(0f, 1f) }) {
        Words(text, size, FontWeight.ExtraBold, height = 1.16f, spacing = -0.02f, smallest = size / 3)
    }
}

/** Asks for a picture of the room. The scene that comes in says which. */
@Composable
fun Backdrop(p: Studio.Picture, ms: Int = 320) {
    val studio = LocalStudio.current
    LaunchedEffect(p) {
        // Coming from the first picture, its own light is on the way already.
        if (studio.top == p || studio.base is Film && studio.glow > 0f) return@LaunchedEffect
        if (p is Studio.Still) studio.dark = p.dark
        studio.fade(p, ms)
    }
}

@Composable
fun NameScene(before: String, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(before) }
    var greeting by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val manager = LocalFocusManager.current
    val ink = LocalInk.current
    Backdrop(Studio.Still.LIGHT)
    fun done() {
        if (greeting) return
        name = name.trim()
        keyboard?.hide()
        manager.clearFocus()
        if (name.isBlank()) onDone("") else greeting = true
    }
    LaunchedEffect(Unit) { delay(260); runCatching { focus.requestFocus() }; keyboard?.show() }
    LaunchedEffect(greeting) { if (greeting) { delay(1900); onDone(name) } }
    // The field has the focus, and takes every other key by itself.
    OnKeys { k -> if (k == Keys.OK) { done(); true } else greeting || k == Keys.UP || k == Keys.DOWN }

    // A keyboard on the screen pushes the question up, as far as it has to.
    val density = LocalDensity.current
    val ime = WindowInsets.ime.getBottom(density) / density.density * 2
    val lift by animateFloatAsState((FIELD_END + 40 - (960 - ime)).coerceIn(0f, 214f), FutureMotion.Springs.layer(0.1f), label = "ime")

    Scenes(greeting) { hi ->
        Box(Modifier.fillMaxSize()) {
            if (hi) {
                At(330, Modifier.arrive(60, 44)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Small(s("נעים להכיר,"), size = 44, lines = 1)
                        Words(name, 132, FontWeight.ExtraBold, height = 1.1f, spacing = -0.02f, smallest = 40)
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().graphicsLayer { translationY = -lift.u.toPx() }) {
                    // Under the status bar there's no room for more than the question.
                    Title(s("איך קוראים לכם?"), 128)
                    val size = if (name.length <= 7) 124 else (124 * 7 / name.length).coerceAtLeast(44)
                    val style = words(size, FontWeight.ExtraBold, ink.text, spacing = -0.02f)
                    At(350, Modifier.arrive(50)) {
                        Box(Modifier.fillMaxWidth().height(150.u), contentAlignment = Alignment.Center) {
                            BasicTextField(
                                name, { name = it.replace("\n", "").take(30) }, Modifier.fillMaxWidth().focusRequester(focus),
                                textStyle = style.copy(textAlign = TextAlign.Center), singleLine = true, cursorBrush = SolidColor(Red),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { done() }),
                            )
                        }
                    }
                    At(512, Modifier.arrive(100, rest = 0.18f), side = 120) { Box(Modifier.fillMaxWidth().height(3.u).background(ink.text)) }
                }
                if (ime < 100) {
                    // OK is always the way on, with a name or without one.
                    val on = name.isNotBlank()
                    At(740, Modifier.arrive(200)) { Swap(on, 1) { Pillow(if (it) s("המשך") else s("בלי שם"), it) } }
                }
            }
        }
    }
}

private const val FIELD_END = 514f

/** What OK does, where the arrows are busy with something else. */
@Composable
fun Pillow(text: String, filled: Boolean) {
    val ink = LocalInk.current
    Box(Modifier.size(300.u, 88.u).then(if (filled) Modifier.background(ink.text, RoundedCornerShape(50)) else Modifier), contentAlignment = Alignment.Center) {
        BasicText(text, style = words(34, FontWeight.Bold, if (filled) ink.onText else ink.muted), maxLines = 1)
    }
}

/** Light or dark: the lights of the room itself. */
@Composable
fun LookScene(before: Boolean, onPick: (Boolean) -> Unit, onBack: () -> Unit) {
    val studio = LocalStudio.current
    val scope = rememberCoroutineScope()
    var dark by remember { mutableStateOf(before) }
    var pushes by remember { mutableIntStateOf(0) }
    val on = forward(); val off = back()
    LaunchedEffect(Unit) {
        val p = if (dark) Studio.Still.PHONE_DARK else Studio.Still.PHONE_LIGHT
        studio.dark = dark
        studio.fade(p, 400)
    }
    BackHandler { onBack() }
    OnKeys { k ->
        val want = when (k) { on -> true; off -> false; Keys.OK -> { onPick(dark); return@OnKeys true }; else -> return@OnKeys true }
        if (want != dark) {
            dark = want
            pushes++
            scope.launch {
                launch { delay(130); studio.dark = want }
                studio.open(if (want) Studio.Still.PHONE_DARK else Studio.Still.PHONE_LIGHT, PhoneScreen, 600)
            }
        }
        true
    }
    Box(Modifier.fillMaxSize()) {
        Title(s("בהיר או כהה?"))
        At(760, Modifier.arrive(150), side = 90) { Swap(dark, if (dark) 1 else -1) { Words(if (it) s("כהה") else s("בהיר"), 76, FontWeight.ExtraBold, height = 1.1f, spacing = -0.02f) } }
        Arrow(Side.START, dark, 40, 780, if (dark) 0 else pushes)
        Arrow(Side.END, !dark, 560, 780, if (dark) pushes else 0)
    }
}

/** The sentence itself grows. [scales] are the system's own text sizes. */
@Composable
fun SizeScene(before: Float, onChange: (Float) -> Unit, onNext: () -> Unit, onBack: () -> Unit) {
    val names = listOf(s("קטן"), s("רגיל"), s("גדול"), s("גדול מאוד"))
    var at by remember { mutableIntStateOf(SCALES.indices.minBy { abs(SCALES[it] - before) }) }
    val on = forward(); val off = back()
    val ink = LocalInk.current
    Backdrop(if (LocalStudio.current.dark) Studio.Still.DARK else Studio.Still.LIGHT)
    BackHandler { onBack() }
    var dir by remember { mutableIntStateOf(1) }
    OnKeys { k ->
        val d = when (k) { on -> 1; off -> -1; Keys.OK -> { onNext(); return@OnKeys true }; else -> 0 }
        if (d != 0 && at + d in SCALES.indices) { at += d; dir = d; onChange(SCALES[at]) }
        true
    }
    // Longer words need a smaller start, so that the largest size still shows the whole sentence.
    val start = if (com.future.sharednav.i18n.Tr.layoutDirection == LayoutDirection.Rtl) 58f else 44f
    val size by animateFloatAsState(start * SCALES[at] * SCALES[at], FutureMotion.Springs.layer(0.05f), label = "size")
    val knob by animateFloatAsState(at / SCALES.lastIndex.toFloat(), FutureMotion.Springs.layer(0.001f), label = "knob")
    Box(Modifier.fillMaxSize()) {
        Title(s("גודל הטקסט"))
        At(235, Modifier.arrive(50)) {
            Box(Modifier.fillMaxWidth().height(400.u), contentAlignment = Alignment.Center) {
                BasicText(s("שבת שלום, ניפגש אחרי הקידוש"), Modifier.padding(horizontal = 20.u), style = words(58, FontWeight.Bold, ink.text, 1.22f, -0.01f).copy(fontSize = (size / 2).sp))
            }
        }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        At(706, Modifier.arrive(200, 0, rest = 0.18f), side = 120) { Box(Modifier.fillMaxWidth().height(6.u).background(ink.text, RoundedCornerShape(50))) }
        At(687, Modifier.arrive(200, 0), side = 120) {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.align(Alignment.CenterStart).graphicsLayer { translationX = (if (rtl) -1 else 1) * knob * 356.u.toPx() }.size(44.u).background(ink.text, RoundedCornerShape(50)))
            }
        }
        At(770, Modifier.arrive(100)) { Swap(at, dir) { Words(names[it], 56, FontWeight.ExtraBold) } }
    }
}

private val SCALES = listOf(0.9f, 1.0f, 1.15f, 1.3f)

/** The last picture, and the way into the phone: the camera flies into its screen, and that is the home screen. */
@Composable
fun ReadyScene(name: String, onLast: () -> Unit, onFinished: () -> Unit, onBack: () -> Unit) {
    val studio = LocalStudio.current
    val dark = remember { studio.dark }
    val film = remember { Film(studio.context, if (dark) "fin_d" else "fin_l", 44) }
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { film.prepare(); studio.fade(film, 350) }
    BackHandler { if (!gone) onBack() }
    Scenes(gone) { flying ->
        if (!flying) Box(Modifier.fillMaxSize()) {
            Title(if (name.isBlank()) s("הכול מוכן") else s("מוכן, {0}", name), 70, 78, 150)
            Buttons(listOf(Button(s("להתחיל")) {
                if (!gone) {
                    gone = true
                    onLast()
                    studio.scope.launch { delay(90); film.play(0, 43, 1750); onFinished() }
                }
            }), 808, 450)
        } else OnKeys { true }
    }
}
