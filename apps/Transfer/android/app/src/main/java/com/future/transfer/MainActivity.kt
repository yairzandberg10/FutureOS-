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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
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
import com.future.transfer.ui.Page
import com.future.transfer.ui.PrimaryButton
import com.future.transfer.ui.QrScanner
import com.future.transfer.ui.QuietButton
import com.future.transfer.ui.TransferTheme
import com.future.transfer.ui.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** A link from the phone's own camera app, waiting until the person chose what to move. */
    private val link = mutableStateOf<PairingLink?>(null)
    private val accessory = mutableStateOf<UsbAccessory?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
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
    stringResource(R.string.welcome_title),
    actions = { PrimaryButton(stringResource(R.string.start), onClick = onNext) },
) {
    Text(stringResource(R.string.welcome_body), style = Type.Body)
    Text(stringResource(R.string.welcome_note), style = Type.Body.copy(color = Ink.Text), modifier = Modifier.padding(top = 16.dp))
}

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
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(20.dp)).background(Ink.Surface).padding(16.dp)) {
                Text(stringResource(R.string.blocked_title), style = Type.Row)
                Text(stringResource(R.string.blocked_body), style = Type.Small, modifier = Modifier.padding(top = 4.dp))
                QuietButton(stringResource(R.string.open_settings)) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }
            }
        }
        for (kind in SHOWN) {
            val on = kind !in off
            val part = counts[kind]
            Row(
                Modifier.fillMaxWidth().clickable { onOff(if (on) off + kind else off - kind) }.heightIn(min = 64.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(kindName(kind)), style = Type.Row)
                    Text(
                        when {
                            !Permissions.granted(context, kind) -> stringResource(R.string.needs_permission)
                            part == null -> stringResource(R.string.counting)
                            part.count == 0 -> stringResource(R.string.nothing_here)
                            kind == Kinds.SETTINGS -> stringResource(R.string.kind_settings_note)
                            part.bytes > 0 -> "${part.count} · \u2066${size(part.bytes)}\u2069"
                            else -> "${part.count}"
                        },
                        style = Type.Small,
                    )
                }
                Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Ink.Red, checkedThumbColor = Color.White, uncheckedTrackColor = Ink.Surface, uncheckedBorderColor = Ink.Line))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Line))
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
            Text(stringResource(R.string.cable_body), style = Type.Body)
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
                Text(stringResource(R.string.code_invalid), style = Type.Small.copy(color = Ink.Red), modifier = Modifier.padding(top = 6.dp))
            }
            Field(stringResource(R.string.address_label), address, "address") { address = it.take(64) }
        }
    } else {
        Page(stringResource(R.string.connect_title), actions = { QuietButton(stringResource(R.string.type_code)) { typing = true } }) {
            Text(stringResource(R.string.connect_body), style = Type.Body)
            // Above the camera: below it, the line fell off the screen of a 16:9 phone.
            Text(stringResource(R.string.cable_hint), style = Type.Small, modifier = Modifier.padding(top = 12.dp))
            Box(Modifier.padding(vertical = 20.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Ink.Surface)) {
                if (camera) {
                    var taken by remember { mutableStateOf(false) }
                    QrScanner(Modifier.matchParentSize()) { text -> if (!taken) PairingLink.parse(text)?.let { taken = true; onLink(it) } }
                }
            }
        }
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
        modifier = Modifier.testTag(tag).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.Surface).padding(18.dp),
    )
}

@Composable
private fun Connecting() {
    BackHandler { Transfer.cancel() }
    Page(stringResource(R.string.connecting), actions = { QuietButton(stringResource(R.string.cancel)) { Transfer.cancel() } }) {
        Text(stringResource(R.string.connecting_note), style = Type.Body)
        CircularProgressIndicator(color = Ink.Red, trackColor = Ink.Surface, modifier = Modifier.padding(top = 32.dp).size(40.dp))
    }
}

@Composable
private fun Running(s: Transfer.State.Running) {
    BackHandler { }
    Page(stringResource(R.string.moving_title), actions = { QuietButton(stringResource(R.string.cancel)) { Transfer.cancel() } }) {
        Text(stringResource(R.string.moving_note), style = Type.Body, modifier = Modifier.padding(bottom = 12.dp))
        val order = Kinds.ORDER
        for (part in s.parts) {
            val tally = s.done[part.kind]
            val finished = s.current.isNotEmpty() && order.indexOf(part.kind) < order.indexOf(s.current)
            val sent = s.bytes[part.kind] ?: 0
            val fraction = when {
                finished -> 1f
                part.bytes > 0 -> (sent.toFloat() / part.bytes).coerceIn(0f, 1f)
                tally != null && part.count > 0 -> (tally.total.toFloat() / part.count).coerceIn(0f, 1f)
                else -> 0f
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(kindName(part.kind)), style = Type.Row)
                    Text(
                        when {
                            part.kind == Kinds.SETTINGS -> ""
                            tally == null && !finished -> stringResource(R.string.waiting)
                            else -> stringResource(R.string.n_of_m, minOf(tally?.total ?: 0, part.count), part.count)
                        },
                        style = Type.Small,
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction }, color = if (finished) Ink.Green else Ink.Red, trackColor = Ink.Surface, drawStopIndicator = {}, gapSize = 0.dp,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                )
            }
        }
    }
}

@Composable
private fun Results(result: Map<String, Tally>) {
    for ((kind, t) in result) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Text(stringResource(kindName(kind)), style = Type.Row)
            val parts = listOfNotNull(
                if (t.added > 0 && kind != Kinds.SETTINGS) stringResource(R.string.n_moved, t.added) else null,
                if (t.existing > 0) stringResource(R.string.n_existing, t.existing) else null,
                if (t.refused > 0) stringResource(R.string.n_refused, t.refused) else null,
                if (t.failed > 0) stringResource(R.string.n_failed, t.failed) else null,
            )
            Text(if (kind == Kinds.SETTINGS) stringResource(R.string.kind_settings_note) else parts.joinToString(" · "), style = Type.Small)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Line))
    }
}

@Composable
private fun Done(s: Transfer.State.Done, onClose: () -> Unit) {
    val clean = s.result.values.all { it.failed == 0 && it.refused == 0 }
    BackHandler(onBack = onClose)
    Page(stringResource(if (clean) R.string.done_title else R.string.done_partial), actions = { PrimaryButton(stringResource(R.string.finish), onClick = onClose) }) { Results(s.result) }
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
