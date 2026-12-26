package com.future.transfer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.future.transfer.data.Permissions
import com.future.transfer.data.PhoneData
import com.future.transfer.net.Connector
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.PairingCode
import com.future.transfer.protocol.PairingLink
import com.future.transfer.protocol.Part
import com.future.transfer.protocol.Tally
import com.future.transfer.ui.Ink
import com.future.transfer.ui.LightButton
import com.future.transfer.ui.NewPhone
import com.future.transfer.ui.Page
import com.future.transfer.ui.PrimaryButton
import com.future.transfer.ui.QrScanner
import com.future.transfer.ui.QuietButton
import com.future.transfer.ui.Studio
import com.future.transfer.ui.TransferTheme
import com.future.transfer.ui.Type
import com.future.transfer.ui.arrive
import com.future.transfer.ui.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** A link from the phone's own camera app, waiting until the person chose what to move. */
    private val link = mutableStateOf<PairingLink?>(null)
    private val accessory = mutableStateOf<UsbAccessory?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        if (savedInstanceState == null) read(intent)
        setContent { TransferTheme { App(link.value, accessory.value) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    override fun onResume() {
        super.onResume()
        accessory.value = Connector(this).accessory()
    }

    private fun read(intent: Intent?) {
        intent?.dataString?.let { link.value = PairingLink.parse(it) }
        if (intent?.action == UsbManager.ACTION_USB_ACCESSORY_ATTACHED) accessory.value = Connector(this).accessory()
    }
}

private enum class Step { WELCOME, CHOOSE, FILES_ACCESS, CONNECT }

private fun kindName(kind: String) = when (kind) {
    Kinds.CONTACTS -> R.string.kind_contacts
    Kinds.CALLS -> R.string.kind_calls
    Kinds.SMS -> R.string.kind_sms
    Kinds.CALENDAR -> R.string.kind_calendar
    Kinds.SETTINGS -> R.string.kind_settings
    Kinds.WALLPAPER -> R.string.kind_wallpaper
    Kinds.SOUNDS -> R.string.kind_sounds
    Kinds.PHOTOS -> R.string.kind_photos
    Kinds.VIDEOS -> R.string.kind_videos
    Kinds.MUSIC -> R.string.kind_music
    else -> R.string.kind_docs
}

/** The order people think of them in, not the order they are sent in. */
private val SHOWN = listOf(
    Kinds.CONTACTS, Kinds.PHOTOS, Kinds.VIDEOS, Kinds.SMS, Kinds.CALLS, Kinds.CALENDAR,
    Kinds.MUSIC, Kinds.DOCS, Kinds.SETTINGS, Kinds.WALLPAPER, Kinds.SOUNDS,
)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun App(link: PairingLink?, accessory: UsbAccessory?) {
    val context = LocalContext.current
    val state by Transfer.state.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    var off by rememberSaveable { mutableStateOf(listOf<String>()) }
    val chosen = SHOWN.filter { it !in off }

    Box(Modifier.semantics { testTagsAsResourceId = true }) {
        when (val s = state) {
            Transfer.State.Connecting -> Connecting()
            is Transfer.State.Running -> Running(s)
            is Transfer.State.Done -> Done(s) { Transfer.reset(); step = Step.WELCOME }
            is Transfer.State.Failed -> Failed(s) { Transfer.reset(); step = Step.CONNECT }
            Transfer.State.Idle -> {
                BackHandler(step != Step.WELCOME) { step = if (step == Step.CONNECT || step == Step.FILES_ACCESS) Step.CHOOSE else Step.WELCOME }
                when (step) {
                    Step.WELCOME -> Welcome { step = Step.CHOOSE }
                    Step.CHOOSE -> Choose(off, { off = it }) {
                        step = if (chosen.any(Permissions::needsAllFiles) && !Permissions.hasAllFiles()) Step.FILES_ACCESS else Step.CONNECT
                    }
                    Step.FILES_ACCESS -> FilesAccess { step = Step.CONNECT }
                    Step.CONNECT -> {
                        val kinds = chosen.filter { Permissions.granted(context, it) }
                        Connect(accessory, onCable = { Transfer.start(context, it, kinds) }, onCode = { code, address -> Transfer.start(context, code, address, kinds) }) {
                            Transfer.start(context, it, kinds)
                        }
                        LaunchedEffect(link) { if (link != null) Transfer.start(context, link, kinds) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Welcome(onNext: () -> Unit) = Page(
    stringResource(R.string.welcome_title), R.drawable.studio_look,
    actions = { PrimaryButton(stringResource(R.string.start), onClick = onNext) },
)

@Composable
private fun Choose(off: List<String>, onOff: (List<String>) -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val counts = remember { mutableStateMapOf<String, Part>() }
    var asked by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked = true; refresh++ }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    LaunchedEffect(refresh) {
        val data = PhoneData(context)
        for (k in SHOWN) if (Permissions.granted(context, k)) counts[k] = withContext(Dispatchers.IO) { data.part(k) } else counts.remove(k)
    }
    val missing = SHOWN.filter { it !in off }.flatMap(Permissions::of).distinct()
        .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    val notifications = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
    // Android 13+ silently refuses the SMS and call log permissions to an app that didn't come from a store.
    val blocked = asked && missing.any { it != Manifest.permission.ACCESS_MEDIA_LOCATION }

    Page(
        stringResource(R.string.choose_title),
        actions = {
            PrimaryButton(stringResource(R.string.next), enabled = off.size < SHOWN.size) {
                if (missing.isNotEmpty() && !asked) ask.launch((missing + notifications).toTypedArray()) else onNext()
            }
        },
    ) {
        if (blocked) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(28.dp)).background(Ink.Tile).padding(18.dp)) {
                Text(stringResource(R.string.blocked_title), style = Type.Row)
                Text(stringResource(R.string.blocked_body), style = Type.Small, modifier = Modifier.padding(top = 4.dp))
                PrimaryButton(stringResource(R.string.open_settings)) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }
            }
        }
        SHOWN.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.arrive(row + 1).fillMaxWidth().padding(bottom = 12.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (kind in pair) {
                    val on = kind !in off
                    Tile(kind, on, Permissions.granted(context, kind), counts[kind], asked, Modifier.weight(1f).fillMaxHeight()) { onOff(if (on) off + kind else off - kind) }
                }
            }
        }
    }
}

/** One thing to take: dark when it's on its way, with its number once the phone let us count. */
@Composable
private fun Tile(kind: String, on: Boolean, granted: Boolean, part: Part?, asked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    val fill by animateColorAsState(if (on) Ink.Text else Ink.Tile, spring(stiffness = 700f), label = "tile")
    val ink = if (on) Color.White else Ink.Text
    val quiet = if (on) Color.White.copy(alpha = 0.72f) else Ink.Muted
    val name = stringResource(kindName(kind))
    Column(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(28.dp)).background(fill)
            .toggleable(on, source, null, role = Role.Checkbox) { onClick() }.heightIn(min = 138.dp).padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Check(on, Modifier.align(Alignment.End))
        Column {
            val number = part != null && part.count > 0 && kind != Kinds.SETTINGS && kind != Kinds.WALLPAPER
            if (number) Text("%,d".format(java.util.Locale.ROOT, part!!.count), style = Type.Number.copy(color = ink), maxLines = 1)
            Text(name, style = if (number) Type.Small.copy(color = quiet) else Type.Row.copy(color = ink))
            val note = when {
                !granted -> if (asked) stringResource(R.string.needs_permission) else null
                kind == Kinds.SETTINGS -> stringResource(R.string.kind_settings_note)
                part == null -> stringResource(R.string.counting)
                part.count == 0 -> stringResource(R.string.nothing_here)
                part.bytes > 0 && number -> "\u2066${size(part.bytes)}\u2069"
                else -> null
            }
            if (note != null) Text(note, style = Type.Small.copy(color = quiet))
        }
    }
}

@Composable
private fun Check(on: Boolean, modifier: Modifier) {
    val at by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 700f), label = "check")
    Canvas(modifier.size(28.dp)) {
        val w = 2.dp.toPx()
        if (at < 1f) drawCircle(Ink.Text.copy(alpha = 0.25f * (1 - at)), size.width / 2 - w / 2, style = Stroke(w))
        if (at > 0f) {
            drawCircle(Color.White, size.width / 2 * at)
            val u = size.width / 24
            drawPath(Path().apply { moveTo(7 * u, 12.6f * u); lineTo(10.6f * u, 16.2f * u); lineTo(17.4f * u, 8.6f * u) }, Ink.Text.copy(alpha = at), style = Stroke(2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun FilesAccess(onNext: () -> Unit) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) { if (Permissions.hasAllFiles()) onNext(); onPauseOrDispose { } }
    Page(
        stringResource(R.string.all_files_title),
        actions = {
            PrimaryButton(stringResource(R.string.open_settings)) {
                if (Build.VERSION.SDK_INT >= 30) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null))) }
                        .onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                }
            }
            QuietButton(stringResource(R.string.skip_these), onNext)
        },
    ) { Text(stringResource(R.string.all_files_body), style = Type.Body) }
}

@Composable
private fun Connect(accessory: UsbAccessory?, onCable: (UsbAccessory) -> Unit, onCode: (String, String) -> Unit, onLink: (PairingLink) -> Unit) {
    val context = LocalContext.current
    var typing by rememberSaveable { mutableStateOf(false) }
    var camera by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camera = it; denied = !it; if (!it) typing = true }
    LaunchedEffect(Unit) { if (!camera && !typing) ask.launch(Manifest.permission.CAMERA) }

    if (accessory != null) {
        Page(stringResource(R.string.cable_title), actions = { PrimaryButton(stringResource(R.string.cable_start)) { onCable(accessory) } }) {
            NewPhone(emptyList(), Modifier.arrive(1).padding(top = 12.dp).fillMaxWidth().height(420.dp))
        }
        return
    }
    if (typing) {
        var code by rememberSaveable { mutableStateOf("") }
        var address by rememberSaveable { mutableStateOf("") }
        val normal = PairingCode.normalize(code)
        Page(
            stringResource(R.string.type_code),
            actions = {
                PrimaryButton(stringResource(R.string.connect), enabled = normal != null) { onCode(normal!!, address.trim()) }
                if (!denied) QuietButton(stringResource(R.string.use_camera)) { typing = false; if (!camera) ask.launch(Manifest.permission.CAMERA) }
            },
        ) {
            if (denied) Text(stringResource(R.string.camera_denied), style = Type.Body, modifier = Modifier.padding(bottom = 8.dp))
            Field(stringResource(R.string.code_label), code, "code") { code = it.take(24) }
            if (code.filter { it.isLetterOrDigit() }.length >= PairingCode.LENGTH && normal == null) {
                Text(stringResource(R.string.code_invalid), style = Type.Small.copy(color = Ink.RedText), modifier = Modifier.padding(top = 6.dp))
            }
            Field(stringResource(R.string.address_label), address, "address") { address = it.take(64) }
        }
    } else {
        Box(Modifier.fillMaxSize().background(Color(0xFF17171A))) {
            if (camera) {
                var taken by remember { mutableStateOf(false) }
                QrScanner(Modifier.matchParentSize()) { text -> if (!taken) PairingLink.parse(text)?.let { taken = true; onLink(it) } }
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.6f), 0.34f to Color.Transparent, 0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))))
            }
            LightBars(false)
            Corners(Modifier.align(Alignment.Center).padding(horizontal = 64.dp).widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f))
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
                Text(stringResource(R.string.connect_title), style = Type.Title.copy(color = Color.White), modifier = Modifier.arrive().semantics { heading() }.padding(top = 36.dp, bottom = 10.dp))
                Text(stringResource(R.string.cable_hint), style = Type.Body.copy(color = Color.White.copy(alpha = 0.8f)), modifier = Modifier.arrive(1))
                Spacer(Modifier.weight(1f))
                LightButton(stringResource(R.string.type_code)) { typing = true }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** The four red corners around the code, breathing slowly while it looks. */
@Composable
private fun Corners(modifier: Modifier) {
    val beat = rememberInfiniteTransition(label = "corners").animateFloat(0f, 1f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "corners")
    Canvas(modifier) {
        val pad = (4 + 7 * beat.value).dp.toPx(); val r = 30.dp.toPx(); val arm = 30.dp.toPx(); val w = 6.dp.toPx()
        for (i in 0..3) rotate(90f * i) {
            drawPath(Path().apply { moveTo(pad, pad + r + arm); lineTo(pad, pad + r); arcTo(Rect(pad, pad, pad + 2 * r, pad + 2 * r), 180f, 90f, false); lineTo(pad + r + arm, pad) }, Ink.Red, style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

/** Dark or light icons in the system's bars, for the one dark screen. */
@Composable
private fun LightBars(dark: Boolean) {
    val view = LocalView.current
    DisposableEffect(dark) {
        val bars = (view.context as? ComponentActivity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = dark; bars?.isAppearanceLightNavigationBars = dark
        onDispose { bars?.isAppearanceLightStatusBars = true; bars?.isAppearanceLightNavigationBars = true }
    }
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    Text(label, style = Type.Small, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
    BasicTextField(
        value, onChange,
        singleLine = true,
        // Codes and addresses are read left to right in every language.
        textStyle = Type.Row.copy(textDirection = TextDirection.Ltr),
        cursorBrush = SolidColor(Ink.Red),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        modifier = Modifier.testTag(tag).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.Tile).padding(20.dp),
    )
}

@Composable
private fun Connecting() {
    BackHandler { Transfer.cancel() }
    Page(stringResource(R.string.connecting), actions = { QuietButton(stringResource(R.string.cancel)) { Transfer.cancel() } }) {
        Text(stringResource(R.string.connecting_note), style = Type.Body, modifier = Modifier.arrive(1))
        NewPhone(emptyList(), Modifier.arrive(2).padding(top = 36.dp).fillMaxWidth().height(440.dp))
    }
}

/** How much of everything is there. A contact weighs something too, so that a move with no files also advances. */
private fun percent(s: Transfer.State.Running): Int {
    var all = 0.0; var done = 0.0
    val now = Kinds.ORDER.indexOf(s.current)
    for (part in s.parts) {
        val weight = part.bytes + part.count * 20_000.0
        all += weight
        val tally = s.done[part.kind]
        done += weight * when {
            s.current.isNotEmpty() && Kinds.ORDER.indexOf(part.kind) < now -> 1.0
            part.bytes > 0 -> ((s.bytes[part.kind] ?: 0).toDouble() / part.bytes).coerceIn(0.0, 1.0)
            tally != null && part.count > 0 -> (tally.total.toDouble() / part.count).coerceIn(0.0, 1.0)
            else -> 0.0
        }
    }
    return if (all == 0.0) 0 else (done / all * 100).toInt().coerceIn(0, 99)
}

@Composable
private fun Running(s: Transfer.State.Running) {
    BackHandler { }
    val percent by animateIntAsState(percent(s), tween(500), label = "percent")
    val part = s.parts.firstOrNull { it.kind == s.current }
    Studio {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.padding(top = 20.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Bottom) {
                // The sign stands on the left of the number in Hebrew too, as people write it.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$percent", style = Type.Percent, modifier = Modifier.alignByBaseline())
                        Text("%", style = Type.Number.copy(fontSize = 52.sp, lineHeight = 60.sp), modifier = Modifier.padding(start = 4.dp).alignByBaseline())
                    }
                }
            }
            Text(if (part == null) stringResource(R.string.moving_title) else stringResource(kindName(part.kind)), style = Type.Title.copy(fontSize = 34.sp, lineHeight = 40.sp))
            val tally = part?.let { s.done[it.kind] }
            Text(
                if (part == null || part.kind == Kinds.SETTINGS || part.count == 0) " " else stringResource(R.string.n_of_m, minOf(tally?.total ?: 0, part.count), part.count),
                style = Type.Body,
            )
            NewPhone(if (part == null) emptyList() else listOf(part.kind), Modifier.padding(top = 20.dp).fillMaxWidth().weight(1f))
            Text(stringResource(R.string.moving_note), style = Type.Small.copy(textAlign = TextAlign.Center), modifier = Modifier.padding(top = 8.dp))
            QuietButton(stringResource(R.string.cancel)) { Transfer.cancel() }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Big numbers of what went over, and one quiet line for whatever didn't. */
@Composable
private fun Results(result: Map<String, Tally>) {
    val order = SHOWN.filter { it in result && it != Kinds.SETTINGS }
    for ((i, kind) in order.withIndex()) {
        val t = result.getValue(kind)
        if (t.total == 0) continue
        Column(Modifier.arrive(i + 1).fillMaxWidth().padding(vertical = 7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("%,d".format(java.util.Locale.ROOT, t.added + t.existing), style = Type.Title, modifier = Modifier.alignByBaseline())
                Text(stringResource(kindName(kind)), style = Type.Body.copy(fontSize = 22.sp), modifier = Modifier.alignByBaseline())
            }
            val rest = listOfNotNull(
                if (t.existing > 0) stringResource(R.string.n_existing, t.existing) else null,
                if (t.refused > 0) stringResource(R.string.n_refused, t.refused) else null,
                if (t.failed > 0) stringResource(R.string.n_failed, t.failed) else null,
            )
            if (rest.isNotEmpty()) Text(rest.joinToString(" · "), style = Type.Small)
        }
    }
    if (Kinds.SETTINGS in result) Text(stringResource(R.string.settings_moved), style = Type.Row, modifier = Modifier.arrive(order.size + 1).padding(top = 8.dp))
}

@Composable
private fun Done(s: Transfer.State.Done, onClose: () -> Unit) {
    val clean = s.result.values.all { it.failed == 0 && it.refused == 0 }
    BackHandler(onBack = onClose)
    Page(
        stringResource(if (clean) R.string.done_title else R.string.done_partial), titleStyle = Type.Huge,
        actions = {
            Text(stringResource(R.string.welcome_note), style = Type.Body, modifier = Modifier.padding(bottom = 6.dp))
            PrimaryButton(stringResource(R.string.finish), onClick = onClose)
        },
    ) { Results(s.result) }
}

@Composable
private fun Failed(s: Transfer.State.Failed, onAgain: () -> Unit) {
    val (title, body) = when (s.problem) {
        Transfer.Problem.NOT_FOUND -> R.string.failed_not_found to R.string.failed_not_found_body
        Transfer.Problem.WRONG_CODE -> R.string.failed_code to R.string.failed_code_body
        Transfer.Problem.DISCONNECTED -> R.string.failed_disconnected to R.string.failed_disconnected_body
    }
    BackHandler(onBack = onAgain)
    Page(stringResource(title), actions = { PrimaryButton(stringResource(R.string.try_again), onClick = onAgain) }) {
        Text(stringResource(body), style = Type.Body)
        Spacer(Modifier.height(16.dp))
        Results(s.done)
    }
}

private fun size(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(java.util.Locale.ROOT, bytes / 1073741824.0)
    else -> "${maxOf(1, bytes shr 20)} MB"
}
