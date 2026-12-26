package com.future.setup.ui

import android.bluetooth.BluetoothDevice
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.future.setup.R
import com.future.setup.receive.BluetoothImport
import com.future.setup.receive.LocalNetwork
import com.future.setup.receive.Receiver
import com.future.setup.receive.UsbLink
import com.future.setup.SetupState
import com.future.setup.s
import com.future.sharednav.theme.FutureMotion
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.PairingCode
import com.future.transfer.protocol.Tally
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

fun kindTitle(kind: String) = when (kind) {
    Kinds.CONTACTS -> s("אנשי קשר"); Kinds.CALLS -> s("יומן שיחות"); Kinds.SMS -> s("הודעות"); Kinds.CALENDAR -> s("אירועים ביומן")
    Kinds.SETTINGS -> s("הגדרות"); Kinds.WALLPAPER -> s("רקעים"); Kinds.SOUNDS -> s("צלצולים"); Kinds.PHOTOS -> s("תמונות")
    Kinds.VIDEOS -> s("סרטונים"); Kinds.MUSIC -> s("מוזיקה"); else -> s("מסמכים")
}

/** The order in which people care about what arrived. */
private val CARE = listOf(Kinds.CONTACTS, Kinds.PHOTOS, Kinds.SMS, Kinds.MUSIC, Kinds.VIDEOS, Kinds.CALLS, Kinds.CALENDAR, Kinds.DOCS, Kinds.WALLPAPER, Kinds.SOUNDS, Kinds.SETTINGS)

private fun number(n: Int) = "%,d".format(java.util.Locale.US, n)

private enum class Spot { PICK, WAY, STEPS, FIND, CODE, CABLE, MOVE, DONE, FAILED }

/**
 * From "which phone did you have" to "it's all here". [onDone] is the way on, and says whether the old
 * phone's look came along; [onBack] is the way out. [prepare] makes sure the phone may do what a way needs.
 */
@Composable
fun TransferFlow(first: Boolean, onDone: (Boolean) -> Unit, onBack: () -> Unit, prepare: (Route.Kind, () -> Unit) -> Unit) {
    val context = LocalContext.current
    val state by Receiver.state.collectAsState()
    val sources = remember { Guides.all(SetupState.nameNearby(context)) }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var way by rememberSaveable { mutableIntStateOf(0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var inside by rememberSaveable { mutableStateOf(Spot.PICK) }
    val source = sources[kind.coerceAtMost(sources.lastIndex)]
    val route = source.routes[way.coerceAtMost(source.routes.lastIndex)]
    val studio = LocalStudio.current
    // The picture of the last result stays while it's on the screen.
    val room = if (studio.dark) Studio.Still.DARK else Studio.Still.LIGHT

    fun begin() = prepare(route.kind) {
        when (route.kind) {
            Route.Kind.APP -> Receiver.waitForApp(context, ownNetwork = !LocalNetwork(context).onWifi())
            Route.Kind.APP_CABLE -> Receiver.waitForCable(context, withApp = true)
            Route.Kind.FILES_CABLE -> Receiver.waitForCable(context, withApp = false)
            Route.Kind.BLUETOOTH -> inside = Spot.FIND
            Route.Kind.SIM -> Receiver.fromSim(context)
            Route.Kind.CARDS -> Receiver.fromContactFiles(context)
        }
    }

    val st = state
    val at = when (st) {
        is Receiver.State.Waiting -> Spot.CODE
        is Receiver.State.Cable -> Spot.CABLE
        is Receiver.State.Running -> Spot.MOVE
        is Receiver.State.Done -> Spot.DONE
        is Receiver.State.Failed -> Spot.FAILED
        Receiver.State.Idle -> inside
    }

    val shown = route.steps.getOrNull(step)?.shown
    PairView(
        when (at) {
            Spot.PICK, Spot.FIND, Spot.CODE -> PairPose(away = true)
            Spot.WAY -> PairPose(source.id, route.link)
            Spot.STEPS -> when (shown) {
                // The cable hangs under the phones, where the number of the step stands.
                is Shown.Phones -> PairPose(source.id, shown.link, shown.old, shown.new, lift = if (shown.link == Link.CABLE) 140 else 96)
                Shown.Sim -> PairPose(source.id, lift = 96)
                else -> PairPose(away = true)
            }
            Spot.CABLE -> PairPose(source.id, Link.CABLE)
            Spot.MOVE -> {
                val run = st as Receiver.State.Running
                PairPose(source.id, if (route.link == Link.NONE) Link.NONE else route.link, lift = 10, moving = moving(run))
            }
            Spot.DONE -> PairPose(source.id, alone = true)
            Spot.FAILED -> PairPose(source.id, faded = true)
        },
    )

    Scenes(at) { a ->
        // The scene that leaves keeps its own words, whatever the state is by now.
        when (a) {
            Spot.PICK -> PickScene(sources, first, kind, room, onBack, onPick = { i ->
                if (i == sources.size) onDone(false) else inside = Spot.WAY
            }, onMove = { if (it != kind) { kind = it; way = 0 } })
            Spot.WAY -> { Backdrop(room); WayScene(source, way, { way = it }, { inside = Spot.PICK }) { step = 0; inside = Spot.STEPS } }
            Spot.STEPS -> { Backdrop(room); StepsScene(source, route, step, { step = it }, { inside = Spot.WAY }, ::begin) }
            Spot.FIND -> { Backdrop(room); FindScene({ inside = Spot.STEPS }) { d, name -> Receiver.fromBluetooth(context, d, name) } }
            Spot.CODE -> { Backdrop(room); CodeScene(remembered(st as? Receiver.State.Waiting)) }
            Spot.CABLE -> { Backdrop(room); CableScene(remembered((st as? Receiver.State.Cable)?.step) ?: UsbLink.Step.CONNECT) }
            Spot.MOVE -> { Backdrop(room); MoveScene(remembered(st as? Receiver.State.Running)) }
            Spot.DONE -> {
                Backdrop(room)
                val result = remembered((st as? Receiver.State.Done)?.result).orEmpty()
                BackHandler { Receiver.clear(); inside = Spot.WAY }
                ResultScene(result, first, onNext = { Receiver.clear(); inside = Spot.PICK; onDone(Kinds.SETTINGS in result) }, onMore = { Receiver.clear(); inside = Spot.PICK })
            }
            Spot.FAILED -> {
                Backdrop(room)
                val failed = remembered(st as? Receiver.State.Failed)
                BackHandler { Receiver.clear(); inside = Spot.WAY }
                Box(Modifier.fillMaxSize()) {
                    if (failed != null) {
                        Title(problemTitle(failed.problem))
                        At(716, Modifier.arrive(120)) { Small(problemText(failed.problem), lines = 2, size = 29) }
                    }
                    Buttons(listOf(Button(s("לנסות שוב")) { Receiver.clear(); inside = Spot.STEPS }, Button(s("דרך אחרת")) { Receiver.clear(); inside = Spot.WAY }), 830)
                }
            }
        }
    }
}

/** The last thing there was: a scene on its way out still needs its words. */
@Composable
private fun <T> remembered(now: T?): T? {
    var last by remember { mutableStateOf(now) }
    if (now != null && now != last) last = now
    return now ?: last
}

@Composable
private fun moving(run: Receiver.State.Running): Moving {
    // A move that stands still shows it: nothing new leaves the old phone until more arrives.
    var busy by remember { mutableStateOf(true) }
    val count = run.done.values.sumOf { it.total } + run.bytes.values.sum()
    LaunchedEffect(count) { busy = true; delay(4000); busy = false }
    val all = run.parts.map { it.kind }.ifEmpty { listOf(run.current.ifEmpty { Kinds.CONTACTS }) }
    return Moving(run.current.ifEmpty { all.first() }, all, busy)
}

// ---------- which phone ----------

/** The old phones stand in the room, and each one turns to the person as it comes. */
private class Turning(private val context: android.content.Context) {
    private val ready = ConcurrentHashMap<String, ImageBitmap>()
    val loaded = mutableStateMapOf<String, Boolean>()
    suspend fun load(id: String) = withContext(Dispatchers.Default) {
        if (loaded[id] == true) return@withContext
        // The one that faces the person first, so there's a picture at once.
        for (i in FRAMES - 1 downTo 0) ready["$id$i"] = context.assets.open("studio/pick_${id}_$i.webp").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
        loaded[id] = true
    }
    fun frame(id: String, t: Float): ImageBitmap? = ready["$id${(t * (FRAMES - 1)).roundToInt().coerceIn(0, FRAMES - 1)}"] ?: ready["$id${FRAMES - 1}"]
    companion object { const val FRAMES = 9 }
}

private fun standing(id: String) = when (id) { "iphone" -> Art.pickIphone; "nokia" -> Art.pickNokia; "navi" -> Art.pickNavi; else -> Art.pickAndroid }

@Composable
private fun PickScene(sources: List<Source>, first: Boolean, before: Int, room: Studio.Still, onBack: () -> Unit, onPick: (Int) -> Unit, onMove: (Int) -> Unit) {
    val context = LocalContext.current
    val turning = remember { Turning(context.applicationContext) }
    LaunchedEffect(Unit) { turning.load(sources[before.coerceAtMost(sources.lastIndex)].id); sources.forEach { turning.load(it.id) } }
    val last = if (first) sources.size else sources.lastIndex
    var at by remember { mutableIntStateOf(before) }
    var dir by remember { mutableIntStateOf(1) }
    var ahead by remember { mutableIntStateOf(0) }
    var behind by remember { mutableIntStateOf(0) }
    val on = forward(); val off = back()
    // Without an old phone, the new one stands there alone.
    Backdrop(if (at == sources.size) (if (room.dark) Studio.Still.PHONE_DARK else Studio.Still.PHONE_LIGHT) else room, 280)
    BackHandler { onBack() }
    OnKeys { k ->
        when (k) {
            on -> if (at < last) { at++; dir = 1; ahead++ }
            off -> if (at > 0) { at--; dir = -1; behind++ }
            Keys.OK -> onPick(at)
        }
        if (at < sources.size) onMove(at)
        true
    }
    Box(Modifier.fillMaxSize()) {
        sources.forEachIndexed { i, x -> StandingPhone(turning, x.id, i == at, if (i < at) 1 else -1) }
        Title(s("מאיזה טלפון עוברים?"), 96)
        At(742, Modifier.arrive(200)) {
            Swap(at, dir) {
                if (it == sources.size) Answer(s("בלי להעביר"), s("אפשר גם אחר כך, מההגדרות"), 68, 1) else Answer(sources[it].title, sources[it].note, 68, 1)
            }
        }
        Arrow(Side.START, at > 0, 40, 430, behind)
        Arrow(Side.END, at < last, 560, 430, ahead)
        Dots(last + 1, at)
    }
}

@Composable
private fun StandingPhone(turning: Turning, id: String, on: Boolean, gone: Int) {
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) gone else -gone
    val x = remember { Animatable(if (on) 0f else side * 430f) }
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(if (on) 0.9f else 0.86f) }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(on) {
        if (on) {
            launch { alpha.animateTo(1f, tween(220)) }
            launch { x.animateTo(0f, FutureMotion.Springs.layer(0.1f)) }
            launch { scale.animateTo(1f, FutureMotion.Springs.layer(0.001f)) }
            turn.snapTo(0f)
            turn.animateTo(1f, tween(850, easing = FutureMotion.EasingDecelerate))
        } else {
            launch { alpha.animateTo(0f, tween(200)) }
            launch { x.animateTo(side * 430f, FutureMotion.Springs.layer(0.1f)) }
            scale.animateTo(0.86f, tween(220))
        }
    }
    // Read here, so the picture comes in when it's ready.
    turning.loaded[id]
    if (!on && alpha.value == 0f) return
    val place = standing(id)
    Canvas(Modifier.fillMaxSize().arrive(0, 0).graphicsLayer { translationX = x.value.u.toPx(); this.alpha = alpha.value; scaleX = scale.value; scaleY = scale.value }) {
        val k = size.width / 640f
        turning.frame(id, turn.value)?.let { drawImage(it, dstOffset = IntOffset((place.x * k).roundToInt(), (place.y * k).roundToInt()), dstSize = IntSize((place.w * k).roundToInt(), (place.h * k).roundToInt())) }
    }
}

// ---------- how ----------

@Composable
private fun WayScene(source: Source, at: Int, onMove: (Int) -> Unit, onBack: () -> Unit, onPick: () -> Unit) {
    var dir by remember { mutableIntStateOf(1) }
    var ahead by remember { mutableIntStateOf(0) }
    var behind by remember { mutableIntStateOf(0) }
    val on = forward(); val off = back()
    BackHandler { onBack() }
    OnKeys { k ->
        when (k) {
            on -> if (at < source.routes.lastIndex) { dir = 1; ahead++; onMove(at + 1) }
            off -> if (at > 0) { dir = -1; behind++; onMove(at - 1) }
            Keys.OK -> onPick()
        }
        true
    }
    Box(Modifier.fillMaxSize()) {
        Title(s("איך מחברים?"))
        At(748, Modifier.arrive(200), side = 72) { Swap(at, dir) { i -> source.routes.getOrNull(i)?.let { Answer(it.title, it.note, 62, 1) } } }
        Arrow(Side.START, at > 0, 22, 780, behind)
        Arrow(Side.END, at < source.routes.lastIndex, 578, 780, ahead)
        Dots(source.routes.size, at)
    }
}

@Composable
private fun StepsScene(source: Source, route: Route, at: Int, onMove: (Int) -> Unit, onBack: () -> Unit, onBegin: () -> Unit) {
    var dir by remember { mutableIntStateOf(1) }
    val on = forward(); val off = back()
    fun previous() { if (at > 0) { dir = -1; onMove(at - 1) } else onBack() }
    fun next() { if (at < route.steps.lastIndex) { dir = 1; onMove(at + 1) } }
    BackHandler { previous() }
    OnKeys { k ->
        when (k) {
            on -> next()
            off -> if (at > 0) previous()
            Keys.OK -> if (at < route.steps.lastIndex) next() else onBegin()
        }
        true
    }
    Box(Modifier.fillMaxSize()) {
        val menu = route.steps.getOrNull(at)?.shown as? Shown.Menu
        CloseUp(source.id, menu)
        if (route.steps.getOrNull(at)?.shown == Shown.Sim) SimCard()
        At(636, Modifier.arrive(100)) {
            Swap(at, dir) { i ->
                val step = route.steps.getOrNull(i) ?: return@Swap
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    FromLeft { Words(if (route.steps.size > 1) "${i + 1}" else "", 36, FontWeight.Bold, color = Red) }
                    // "Future Transfer" stays on one line.
                    Words(step.text.replace("Future ", "Future\u00A0"), 50, FontWeight.ExtraBold, Modifier.padding(top = 4.u), lines = 2, spacing = -0.02f, smallest = 34)
                    if (step.note != null) Small(step.note, Modifier.padding(top = 6.u), 2, size = 28)
                }
            }
        }
        if (route.steps.size > 1) Dots(route.steps.size, at)
    }
}

/** The old keypad phone from close, with its menu walking to the right row. The names in the menus are what people look for. */
@Composable
private fun CloseUp(id: String, menu: Shown.Menu?) {
    val studio = LocalStudio.current
    val nokia = id == "nokia"
    var last by remember { mutableStateOf(menu) }
    if (menu != null) last = menu
    val alpha by animateFloatAsState(if (menu != null) 1f else 0f, tween(if (menu != null) 300 else 160), label = "close")
    val up by animateFloatAsState(if (menu != null) 0f else 60f, FutureMotion.Springs.layer(0.1f), label = "up")
    val m = last ?: return
    if (alpha == 0f && menu == null) return
    val place = if (nokia) Art.closeNokia else Art.closeNavi
    val screen = if (nokia) Art.closeNokiaScreen else Art.closeNaviScreen
    val rows = if (nokia) 5 else 6
    val h = screen.h / rows
    // The picture has a left and a right of its own.
    FromLeft {
        Box(Modifier.fillMaxSize().arrive(0, 60).graphicsLayer { this.alpha = alpha; translationY = up.u.toPx() }.clearAndSetSemantics { }) {
            Image(
                studio.image(if (nokia) R.drawable.studio_close_nokia else R.drawable.studio_close_navi), null,
                Modifier.offset(place.x.u, place.y.u).size(place.w.u, place.h.u),
            )
            Box(Modifier.offset(screen.x.u, screen.y.u).size(screen.w.u, screen.h.u).clip(RoundedCornerShape(screen.corner.u)).background(if (nokia) Color(0xFFEEF3FB) else Color(0xFF101216))) {
                Menu(m, h, nokia)
            }
        }
    }
}

@Composable
private fun Menu(m: Shown.Menu, h: Float, nokia: Boolean) {
    var to by remember(m) { mutableIntStateOf(0) }
    LaunchedEffect(m) { delay(550); to = m.at }
    val y by animateFloatAsState(to * h, FutureMotion.Springs.layer(0.1f), label = "row")
    val rtl = com.future.sharednav.i18n.Tr.layoutDirection
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides rtl) {
        Box(Modifier.fillMaxWidth().height(h.u).background(if (nokia) Color(0xFF1D57B8) else Color.Transparent))
        Box(Modifier.offset(y = h.u).graphicsLayer { translationY = y.u.toPx() }.fillMaxWidth().height(h.u).background(if (nokia) Color(0xFFFFD34D) else Color(0xFF2F3541)))
        Column {
            (listOf(m.title) + m.rows).forEachIndexed { i, text ->
                Box(Modifier.fillMaxWidth().height(h.u).padding(horizontal = (h * 0.35f).u), contentAlignment = Alignment.CenterStart) {
                    BasicText(text, style = words((h * 0.56f).toInt(), FontWeight.Medium, if (nokia && i > 0) Color(0xFF111111) else if (i == 0) Color.White else Color(0xFFEEEEEE)).copy(textAlign = TextAlign.Start), maxLines = 1)
                }
            }
        }
    }
}

/** The card goes up out of the old phone, across, and into the new one. Over and over. */
@Composable
private fun SimCard() {
    val clock = rememberClock()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxSize()) {
        val k = size.width / 640f
        val t = (clock.floatValue - 0.35f) % 3f
        if (t < 0) return@Canvas
        fun ease(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        val rise = ease(0f, 0.45f); val across = ease(0.65f, 1.45f); val sink = ease(1.55f, 1.9f)
        val x = (412f + (156f - 412f) * across).let { if (rtl) it else 640f - 72f - it }
        val y = 330f - 60 * rise - 60 * 4 * across * (1 - across) + 60 * sink
        val s = (0.7f + 0.55f * rise - 0.6f * sink) * k
        val a = rise * (1 - sink)
        if (a <= 0f) return@Canvas
        drawContext.canvas.save()
        drawContext.canvas.translate((x + 36) * k, (y + 46) * k)
        drawContext.canvas.scale(s, s)
        drawContext.canvas.translate(-36f, -46f)
        val card = androidx.compose.ui.graphics.Path().apply { moveTo(10f, 0f); lineTo(44f, 0f); lineTo(72f, 26f); lineTo(72f, 82f); quadraticTo(72f, 92f, 62f, 92f); lineTo(10f, 92f); quadraticTo(0f, 92f, 0f, 82f); lineTo(0f, 10f); quadraticTo(0f, 0f, 10f, 0f); close() }
        drawPath(card, Color(0xFFF4F4F6), a)
        drawPath(card, Color(0x2E000000), a, androidx.compose.ui.graphics.drawscope.Stroke(1.6f))
        drawRoundRect(Color(0xFFD9A648), Offset(16f, 42f), Size(40f, 34f), androidx.compose.ui.geometry.CornerRadius(7f), alpha = a)
        val gold = Color(0xFF8D6521)
        for (y1 in listOf(54f, 64f)) { drawLine(gold, Offset(16f, y1), Offset(29f, y1), 1.8f, alpha = a); drawLine(gold, Offset(43f, y1), Offset(56f, y1), 1.8f, alpha = a) }
        for (x1 in listOf(29f, 43f)) drawLine(gold, Offset(x1, 42f), Offset(x1, 76f), 1.8f, alpha = a)
        drawContext.canvas.restore()
    }
}

// ---------- waiting for the old phone ----------

/** Phones that answer over Bluetooth, one above the other. */
@Composable
private fun FindScene(onBack: () -> Unit, onPick: (BluetoothDevice, String) -> Unit) {
    val context = LocalContext.current
    val found = remember { mutableStateListOf<Pair<BluetoothDevice, String>>() }
    var on by remember { mutableStateOf<Boolean?>(null) }
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { on = withContext(Dispatchers.IO) { BluetoothImport.turnOn(context) } }
    DisposableEffect(on) {
        val search = if (on == true) runCatching {
            BluetoothImport.search(context) { d, name -> if (found.none { it.first.address == d.address }) found += d to name }
        }.getOrNull() else null
        onDispose { search?.close() }
    }
    BackHandler { onBack() }
    if (on == false) {
        Box(Modifier.fillMaxSize()) {
            Title(problemTitle(Receiver.Problem.NO_BLUETOOTH))
            At(716, Modifier.arrive(120)) { Small(problemText(Receiver.Problem.NO_BLUETOOTH)) }
            Buttons(listOf(Button(s("חזרה"), onBack)), 830)
        }
        return
    }
    OnKeys { k ->
        when (k) {
            Keys.DOWN -> if (at < found.lastIndex) at++
            Keys.UP -> if (at > 0) at--
            Keys.OK -> found.getOrNull(at)?.let { onPick(it.first, it.second) }
        }
        true
    }
    Box(Modifier.fillMaxSize()) {
        Waves(found.isEmpty())
        Title(s("בחרו את הטלפון הישן"))
        found.forEachIndexed { i, (d, name) -> androidx.compose.runtime.key(d.address) { WheelRow("\u2068$name\u2069", i - at, 410, 118, 84) } }
        Arrow(Side.UP, at > 0, 300, 230)
        Arrow(Side.DOWN, at < found.lastIndex, 300, 730)
        At(800, Modifier.arrive(200)) { Small(if (found.isEmpty()) s("מחפשים טלפונים") else s("השאירו את מסך הבלוטות' שלו פתוח")) }
    }
}

/** Rings that go out from the middle while the phone looks for the other one. */
@Composable
private fun Waves(strong: Boolean) {
    val clock = rememberClock()
    val a by animateFloatAsState(if (strong) 1f else 0.25f, tween(400), label = "waves")
    Canvas(Modifier.fillMaxSize().arrive(100, 0)) {
        val k = size.width / 640f
        val c = Offset(320 * k, 480 * k)
        for (i in 0..3) {
            val u = (clock.floatValue * 0.32f + i / 4f) % 1f
            drawCircle(Red, (30 + u * 250) * k, c, sin(u * Math.PI).toFloat() * 0.8f * a, androidx.compose.ui.graphics.drawscope.Stroke(5 * k * (1 - 0.5f * u)))
        }
        if (strong) drawCircle(Red, 13 * k, c)
    }
}

@Composable
private fun CodeScene(st: Receiver.State.Waiting?) {
    val context = LocalContext.current
    BackHandler { Receiver.cancel() }
    val link = st?.link
    if (link == null) {
        OnKeys { true }
        Box(Modifier.fillMaxSize()) { Waves(true); Title(s("רגע, פותחים חיבור")) }
        return
    }
    Box(Modifier.fillMaxSize()) {
        Title(s("סרקו מהטלפון הישן"), 78, 54)
        At(168, Modifier.arrive(0, 40, scale = 0.8f)) { Code(link.encode()) }
        // Letters and numbers of a code read from the left in every language.
        At(594, Modifier.arrive(400)) { FromLeft { Words(PairingCode.display(link.code), 44, FontWeight.Bold, spacing = 0.02f) } }
        At(662, Modifier.arrive(450)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    st.wrongCode -> Small(s("מישהו ניסה להתחבר עם קוד אחר. בדקו את הקוד ונסו שוב."), color = LocalInk.current.alert, size = 28)
                    link.ssid != null -> {
                        Small(s("אם הטלפון הישן מבקש להתחבר לרשת:"), lines = 1, size = 28)
                        FromLeft { Small("${link.ssid}   ${link.password.orEmpty()}", lines = 1, color = LocalInk.current.text, size = 28) }
                    }
                    else -> Small(s("שני הטלפונים באותה רשת Wi-Fi"), lines = 1, size = 28)
                }
            }
        }
        // The other way to meet: a network of this phone's own, or the one at home.
        Buttons(listOf(Button(if (st.hotspot) s("דרך ה-Wi-Fi") else s("בלי Wi-Fi")) { Receiver.waitForApp(context, ownNetwork = !st.hotspot) }), 812, 600)
    }
}

/** Always dark on white, in both looks: a camera needs it that way. Its squares fly in and settle. */
@Composable
private fun Code(text: String) {
    val m = remember(text) { matrix(text) }
    val fly = remember(text) { Animatable(0f) }
    LaunchedEffect(text) { delay(80); fly.animateTo(1f, tween(1100, easing = Linear)) }
    Box(Modifier.size(400.u).shadow(24.u, RoundedCornerShape(44.u), ambientColor = Color(0x66202430), spotColor = Color(0x66202430)).background(Color.White, RoundedCornerShape(44.u)).padding(30.u)) {
        Canvas(Modifier.fillMaxSize()) {
            val n = m.width
            // Whole pixels, so the squares don't blur into each other.
            val cell = kotlin.math.floor(size.width / n).coerceAtLeast(1f)
            val start = (size.width - cell * n) / 2
            val u = fly.value
            for (y in 0 until n) for (x in 0 until n) if (m.get(x, y)) {
                val dx = x - n / 2f; val dy = y - n / 2f
                val v = if (u >= 1f) 1f else (u * 2 - hypot(dx, dy) / (n * 0.71f)).coerceIn(0f, 1f)
                if (v <= 0f) continue
                val e = 1 - (1 - v) * (1 - v) * (1 - v)
                val s = cell * e
                val out = cell * (1 - e) * 1.4f
                drawRect(Color(0xFF101013), Offset(start + x * cell + (cell - s) / 2 + dx * out, start + y * cell + (cell - s) / 2 + dy * out), Size(s, s))
            }
        }
    }
}

private fun matrix(text: String): BitMatrix =
    QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L))

@Composable
private fun CableScene(step: UsbLink.Step) {
    BackHandler { Receiver.cancel() }
    OnKeys { true }
    val (title, text) = when (step) {
        UsbLink.Step.CONNECT -> s("חברו את הכבל") to s("משני הצדדים, מטלפון לטלפון")
        UsbLink.Step.OPEN_APP -> s("אשרו בטלפון הישן") to s("שאפשר לפתוח את Future Transfer")
        UsbLink.Step.APP_MISSING -> s("האפליקציה לא נפתחה") to s("התקינו בו את Future Transfer, ואז נתקו את הכבל וחברו שוב")
        UsbLink.Step.ALLOW_FILES -> s("אשרו בטלפון הישן") to s("פתחו את הנעילה שלו, ובחרו העברת קבצים או אמון במכשיר")
    }
    Box(Modifier.fillMaxSize()) {
        At(84, Modifier.arrive()) { Swap(title, 1) { Words(it, 56, FontWeight.Bold, spacing = -0.01f) } }
        At(772, Modifier.arrive(100)) { Swap(text, 1) { Small(it, lines = 3) } }
    }
}

// ---------- moving ----------

@Composable
private fun MoveScene(st: Receiver.State.Running?) {
    var asking by remember { mutableStateOf(false) }
    BackHandler { asking = !asking }
    if (st == null) return
    Scenes(asking) { ask ->
        Box(Modifier.fillMaxSize()) {
            if (ask) {
                Title(s("לעצור את ההעברה?"))
                At(728, Modifier.arrive(100)) { Small(s("מה שהגיע נשאר, ואפשר להמשיך אחר כך"), size = 29) }
                Buttons(listOf(Button(s("להמשיך")) { asking = false }, Button(s("לעצור")) { Receiver.cancel() }), 826)
            } else {
                OnKeys { true }
                Progress(st)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Progress(st: Receiver.State.Running) {
    val total = st.parts.sumOf { it.count.toLong() }
    // By size when there are files, by count when there aren't.
    val size = st.parts.sumOf { it.bytes }
    val came = st.done.values.sumOf { it.total }
    val part = when {
        size > 0 -> st.bytes.values.sum().toFloat() / size
        total > 0 -> came.toFloat() / total
        else -> null
    }?.coerceIn(0f, 1f)
    // The number runs after the truth and never ahead of it.
    val smooth by animateFloatAsState(part ?: 0f, tween(500, easing = Linear), label = "part")
    At(52, Modifier.arrive(0, -30)) {
        FromLeft {
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(if (part != null) "${(smooth * 100).toInt()}" else number(came), Modifier.alignByBaseline(), style = words(146, FontWeight.ExtraBold, LocalInk.current.text, 1f, -0.05f))
                if (part != null) BasicText("%", Modifier.alignByBaseline().padding(start = 6.u), style = words(72, FontWeight.Bold, LocalInk.current.text, 1f))
            }
        }
    }
    At(762, Modifier.arrive(150)) {
        val kind = st.current
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Swap(kind, 1) { Words(if (it.isEmpty()) s("מתחילים") else kindTitle(it), 60, FontWeight.ExtraBold, height = 1.1f, spacing = -0.02f) }
            val n = st.done[kind]?.total ?: 0
            val of = st.parts.firstOrNull { it.kind == kind }?.count ?: 0
            Small(if (kind.isEmpty() || of == 0 && n == 0) s("השאירו את הטלפונים קרובים") else if (of > 0) s("{0} מתוך {1}", number(n), number(of)) else number(n), Modifier.padding(top = 4.u), 1)
        }
    }
}

@Composable
private fun ResultScene(result: Map<String, Tally>, first: Boolean, onNext: () -> Unit, onMore: () -> Unit) {
    val not = result.filterKeys { it != Kinds.SETTINGS }.values.sumOf { it.refused + it.failed }
    val before = result.values.sumOf { it.existing }
    // What is here now, new or from before.
    val here = CARE.mapNotNull { k -> result[k]?.let { k to it.added + it.existing } }.filter { it.second > 0 }
    val big = here.filter { it.first != Kinds.SETTINGS }.take(3).ifEmpty { here.take(3) }
    val rest = here - big.toSet()
    Box(Modifier.fillMaxSize()) {
        Title(if (not == 0) s("הכול כאן.") else s("כמעט הכול כאן."), 66, if (not == 0) 100 else 78, 250)
        Row(Modifier.align(Alignment.TopCenter).offset(y = 576.u).fillMaxWidth().padding(horizontal = 32.u)) {
            big.forEachIndexed { i, (k, n) ->
                Column(Modifier.weight(1f).arrive(400 + 80 * i), horizontalAlignment = Alignment.CenterHorizontally) {
                    val up = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { delay(400L + 80 * i); up.animateTo(1f, tween(900, easing = FutureMotion.EasingDecelerate)) }
                    FromLeft { Words(number((n * up.value).roundToInt()), 62, FontWeight.ExtraBold, height = 1.1f, spacing = -0.02f) }
                    Small(kindTitle(k), lines = 1, size = 27)
                }
            }
        }
        val note = when {
            not > 0 -> s("{0} לא עברו: הטלפון לא תומך בהם, או שלא נקראו", number(not))
            rest.isNotEmpty() -> s("וגם {0}", rest.joinToString(", ") { (k, n) -> if (k == Kinds.SETTINGS) kindTitle(k) else "${kindTitle(k)} \u2066${number(n)}\u2069" })
            before > 0 -> s("{0} כבר היו כאן ולא נכנסו פעמיים", number(before))
            else -> s("בטלפון הישן לא נמחק כלום.")
        }
        At(730, Modifier.arrive(750), side = 32) { Small(note, lines = 2, size = 28) }
        Buttons(listOf(Button(if (first) s("המשך") else s("סיום"), onNext), Button(s("להעביר עוד"), onMore)), 822, 900)
    }
}

private fun problemTitle(p: Receiver.Problem) = when (p) {
    Receiver.Problem.DISCONNECTED -> s("החיבור נותק")
    Receiver.Problem.NO_ROUTE -> s("לא נפתח חיבור")
    Receiver.Problem.NO_BLUETOOTH -> s("הבלוטות' לא נדלק")
    Receiver.Problem.REFUSED -> s("הטלפון הישן לא אישר")
    Receiver.Problem.NO_CABLE -> s("הכבל לא מתאים")
    Receiver.Problem.NOTHING -> s("לא נמצא מה להעביר")
    Receiver.Problem.NOT_ALLOWED -> s("חסר אישור")
}

private fun problemText(p: Receiver.Problem) = when (p) {
    Receiver.Problem.DISCONNECTED -> s("מה שהגיע נשמר, וניסיון נוסף ימשיך מאותו מקום")
    Receiver.Problem.NO_ROUTE -> s("חברו את הטלפון ל-Wi-Fi, או נסו שוב")
    Receiver.Problem.NO_BLUETOOTH -> s("הפעילו אותו בהגדרות ונסו שוב.")
    Receiver.Problem.REFUSED -> s("אשרו את הבקשה בשני הטלפונים. אם לא מופיעה בקשה, בחרו דרך אחרת")
    Receiver.Problem.NO_CABLE -> s("נסו כבל USB-C שמעביר גם נתונים, או דרך אחרת")
    Receiver.Problem.NOT_ALLOWED -> s("נסו שוב, ואשרו את מה שהטלפון שואל")
    Receiver.Problem.NOTHING -> s("בדקו את השלבים בטלפון הישן, או בחרו דרך אחרת")
}
