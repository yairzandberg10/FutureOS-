package com.future.setup.ui

import android.bluetooth.BluetoothDevice
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.setup.receive.BluetoothImport
import com.future.setup.receive.LocalNetwork
import com.future.setup.receive.Receiver
import com.future.setup.receive.UsbLink
import com.future.setup.s
import com.future.sharednav.components.FutureCard
import com.future.sharednav.components.FutureIndeterminateProgressBar
import com.future.sharednav.components.FutureProgressBar
import com.future.sharednav.components.FutureSettingItem
import com.future.sharednav.components.FutureSpinner
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.mutedTextColor
import com.future.sharednav.theme.rememberFutureType
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.PairingCode
import com.future.transfer.protocol.Tally
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun kindTitle(kind: String) = when (kind) {
    Kinds.CONTACTS -> s("אנשי קשר"); Kinds.CALLS -> s("יומן שיחות"); Kinds.SMS -> s("הודעות"); Kinds.CALENDAR -> s("אירועים ביומן")
    Kinds.SETTINGS -> s("הגדרות"); Kinds.WALLPAPER -> s("רקעים"); Kinds.SOUNDS -> s("צלצולים"); Kinds.PHOTOS -> s("תמונות")
    Kinds.VIDEOS -> s("סרטונים"); Kinds.MUSIC -> s("מוזיקה"); else -> s("מסמכים")
}

private fun kindIcon(kind: String) = when (kind) {
    Kinds.CONTACTS -> FutureIcons.Contacts; Kinds.CALLS -> FutureIcons.Call; Kinds.SMS -> FutureIcons.Chat; Kinds.CALENDAR -> FutureIcons.CalendarToday
    Kinds.SETTINGS -> FutureIcons.Tune; Kinds.WALLPAPER -> FutureIcons.Wallpaper; Kinds.SOUNDS -> FutureIcons.Notifications; Kinds.PHOTOS -> FutureIcons.Image
    Kinds.VIDEOS -> FutureIcons.PlayCircle; Kinds.MUSIC -> FutureIcons.MusicNote; else -> FutureIcons.Description
}

/** From "which phone did you have" to "here is what arrived". [onDone] is the way on, [onBack] the way out. */
@Composable
fun TransferFlow(theme: FutureTheme, first: Boolean, top: @Composable () -> Unit, onDone: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by Receiver.state.collectAsState()
    val sources = remember { Guides.all() }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var routeKind by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val source = sources.firstOrNull { it.id == sourceId }
    val route = source?.routes?.firstOrNull { it.kind.name == routeKind }

    fun begin(r: Route) {
        when (r.kind) {
            Route.Kind.APP -> Receiver.waitForApp(context, ownNetwork = !LocalNetwork(context).onWifi())
            Route.Kind.APP_CABLE -> Receiver.waitForCable(context, withApp = true)
            Route.Kind.FILES_CABLE -> Receiver.waitForCable(context, withApp = false)
            Route.Kind.BLUETOOTH -> searching = true
            Route.Kind.SIM -> Receiver.fromSim(context)
            Route.Kind.CARDS -> Receiver.fromContactFiles(context)
        }
    }

    when (val st = state) {
        is Receiver.State.Waiting -> {
            BackHandler { Receiver.cancel() }
            WaitingForApp(theme, st, top)
        }
        is Receiver.State.Cable -> {
            BackHandler { Receiver.cancel() }
            CablePage(theme, st, top)
        }
        is Receiver.State.Running -> {
            var asking by remember { mutableStateOf(false) }
            BackHandler { asking = !asking }
            if (asking) ReadPage(
                theme, s("לעצור את ההעברה?"), s("מה שכבר הגיע נשאר בטלפון. אפשר להמשיך אחר כך מאותו מקום."), top = top,
                buttons = listOf(Button(s("להמשיך להעביר")) { asking = false }, Button(s("לעצור"), primary = false) { Receiver.cancel() }),
            ) else Running(theme, st, top)
        }
        is Receiver.State.Done -> {
            BackHandler { Receiver.clear(); routeKind = null }
            Result(theme, s("ההעברה הסתיימה"), null, st.result, top, listOf(
                Button(if (first) s("המשך") else s("סיום")) { Receiver.clear(); onDone() },
                Button(s("להעביר עוד"), primary = false) { Receiver.clear(); routeKind = null },
            ))
        }
        is Receiver.State.Failed -> {
            BackHandler { Receiver.clear(); routeKind = null }
            Result(theme, problemTitle(st.problem), problemText(st.problem), st.done, top, listOf(
                Button(s("לנסות שוב")) { Receiver.clear() },
                Button(s("דרך אחרת"), primary = false) { Receiver.clear(); routeKind = null },
            ))
        }
        Receiver.State.Idle -> when {
            route != null && searching -> {
                BackHandler { searching = false }
                PickPhone(theme, top, onPick = { d, name -> searching = false; Receiver.fromBluetooth(context, d, name) }, onBack = { searching = false })
            }
            route != null -> {
                BackHandler { routeKind = null }
                ReadPage(theme, route.title, s("עובר: {0}", route.brings), top = top, buttons = listOf(Button(s("התחלה")) { begin(route) }, Button(s("חזרה"), primary = false) { routeKind = null })) {
                    Steps(theme, route.steps)
                }
            }
            source != null -> {
                BackHandler { sourceId = null }
                ChoicePage(
                    theme, source.title, s("איך להעביר? אפשר להשתמש ביותר מדרך אחת."), top = top,
                    choices = source.routes.map { r -> Choice(r.title, r.brings, r.icon) { routeKind = r.kind.name } },
                )
            }
            else -> {
                BackHandler { onBack() }
                ChoicePage(
                    theme, s("איזה טלפון היה לכם?"), s("אפשר להעביר ממנו את מה שיש בו. שום דבר לא נמחק מהטלפון הישן."), top = top,
                    choices = sources.map { x -> Choice(x.title, null, x.icon) { sourceId = x.id } },
                    apart = if (first) Choice(s("בלי להעביר"), s("אפשר גם אחר כך, מההגדרות"), FutureIcons.SkipNext) { onDone() } else null,
                )
            }
        }
    }
}

@Composable
private fun WaitingForApp(theme: FutureTheme, st: Receiver.State.Waiting, top: @Composable () -> Unit) {
    val context = LocalContext.current
    val type = rememberFutureType()
    val link = st.link
    if (link == null) {
        ReadPage(theme, s("רגע, פותחים חיבור"), null, top = top, buttons = listOf(Button(s("ביטול"), primary = false) { Receiver.cancel() })) {
            Column(Modifier.padding(FutureDimens.spacingXl)) { FutureSpinner(theme) }
        }
        return
    }
    ReadPage(
        theme, s("סרקו מהטלפון הישן"), null, top = top,
        buttons = listOf(
            Button(s("ביטול"), primary = false) { Receiver.cancel() },
            Button(if (st.hotspot) s("דרך ה-Wi-Fi") else s("בלי Wi-Fi"), primary = false) { Receiver.waitForApp(context, ownNetwork = !st.hotspot) },
        ),
    ) {
        Centered {
            Qr(link.encode(), 178.dp)
            // Latin letters read left to right in every language.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    PairingCode.display(link.code), color = theme.textColor, fontSize = type.screenTitle, fontWeight = FutureTypography.weightBold, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = FutureDimens.spacingMd),
                )
            }
        }
        if (st.wrongCode) Note(theme, s("מישהו ניסה להתחבר עם קוד אחר. בדקו את הקוד ונסו שוב."), center = true, color = theme.dangerColor)
        if (link.ssid != null) {
            Note(theme, s("אם מתבקשים להתחבר ל-Wi-Fi, זו הרשת:"), center = true)
            Note(theme, "\u2066${link.ssid}\u2069", center = true, color = theme.textColor)
            Note(theme, s("סיסמה: {0}", "\u2066${link.password.orEmpty()}\u2069"), center = true, color = theme.textColor)
        } else Note(theme, s("שני הטלפונים צריכים להיות באותה רשת Wi-Fi."), center = true)
    }
}

@Composable
private fun CablePage(theme: FutureTheme, st: Receiver.State.Cable, top: @Composable () -> Unit) {
    val (title, text) = when (st.step) {
        UsbLink.Step.CONNECT -> s("חברו את הכבל") to s("חברו את שני הטלפונים בכבל USB-C. הטלפון הזה עובד עכשיו כמו מחשב.")
        UsbLink.Step.OPEN_APP -> s("אשרו בטלפון הישן") to s("בטלפון הישן תופיע שאלה אם לפתוח את {0}. אשרו.", "Future Transfer")
        UsbLink.Step.APP_MISSING -> s("האפליקציה לא נפתחה") to s("בדקו שהתקנתם בטלפון הישן את {0}, ואז נתקו את הכבל וחברו שוב.", "Future Transfer")
        UsbLink.Step.ALLOW_FILES -> s("אשרו בטלפון הישן") to s("פתחו את הנעילה שלו, ובחרו העברת קבצים. באייפון אשרו לסמוך על המכשיר.")
    }
    ReadPage(theme, title, text, top = top, buttons = listOf(Button(s("ביטול"), primary = false) { Receiver.cancel() })) {
        Column(Modifier.padding(FutureDimens.spacingXl)) { FutureIndeterminateProgressBar(theme) }
    }
}

@Composable
private fun PickPhone(theme: FutureTheme, top: @Composable () -> Unit, onPick: (BluetoothDevice, String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val found = remember { mutableStateListOf<Pair<BluetoothDevice, String>>() }
    var on by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { on = withContext(Dispatchers.IO) { BluetoothImport.turnOn(context) } }
    DisposableEffect(on) {
        val search = if (on == true) runCatching {
            BluetoothImport.search(context) { d, name -> if (found.none { it.first.address == d.address }) found += d to name }
        }.getOrNull() else null
        onDispose { search?.close() }
    }
    if (on == false) {
        ReadPage(theme, problemTitle(Receiver.Problem.NO_BLUETOOTH), problemText(Receiver.Problem.NO_BLUETOOTH), top = top, buttons = listOf(Button(s("חזרה"), onClick = onBack)))
        return
    }
    ChoicePage(
        theme, s("בחרו את הטלפון הישן"), s("השאירו את מסך הבלוטות' פתוח בטלפון הישן, כדי שהוא יופיע כאן."), top = top,
        choices = found.map { (d, name) -> Choice(name, null, FutureIcons.Smartphone) { onPick(d, name) } },
        apart = Choice(s("חזרה"), null, FutureIcons.ArrowBack, onBack),
        after = { Column(Modifier.padding(horizontal = FutureDimens.spacingXl, vertical = FutureDimens.spacingMd)) { FutureSpinner(theme, label = s("מחפשים טלפונים")) } },
    )
}

@Composable
private fun Running(theme: FutureTheme, st: Receiver.State.Running, top: @Composable () -> Unit) {
    val total = st.parts.sumOf { it.count.toLong() }
    // By size when there are files, by count when there aren't.
    val size = st.parts.sumOf { it.bytes }
    val progress = when {
        size > 0 -> (st.bytes.values.sum().toFloat() / size)
        total > 0 -> st.done.values.sumOf { it.total }.toFloat() / total
        else -> null
    }
    ReadPage(
        theme, s("הנתונים עוברים"), if (st.from.isBlank()) null else s("מתוך {0}", "\u2068${st.from}\u2069"), top = top, buttons = emptyList(),
    ) {
        Column(Modifier.padding(horizontal = FutureDimens.spacingXl, vertical = FutureDimens.spacingSm)) {
            if (progress == null) FutureIndeterminateProgressBar(theme) else FutureProgressBar(progress.coerceIn(0f, 1f), theme)
        }
        FutureCard(theme) {
            val kinds = (st.parts.map { it.kind } + st.done.keys).distinct().sortedBy { Kinds.ORDER.indexOf(it) }
            kinds.forEach { k ->
                val n = st.done[k]?.total ?: 0
                val of = st.parts.firstOrNull { it.kind == k }?.count ?: 0
                Line(theme, kindTitle(k), if (of > 0) s("{0} מתוך {1}", n, of) else "$n", kindIcon(k))
            }
        }
        Note(theme, s("השאירו את שני הטלפונים קרובים ומחוברים לחשמל, אם אפשר."))
    }
}

@Composable
private fun Line(theme: FutureTheme, title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val type = rememberFutureType()
    FutureSettingItem(title, theme, null, icon = icon, showChevron = false) {
        Text(value, color = theme.mutedTextColor, fontSize = type.dialog)
    }
}

@Composable
private fun Result(theme: FutureTheme, title: String, text: String?, result: Map<String, Tally>, top: @Composable () -> Unit, buttons: List<Button>) {
    ReadPage(theme, title, text, top = top, buttons = buttons) {
        if (result.isNotEmpty()) FutureCard(theme) {
            result.forEach { (k, t) ->
                // What is here now, new or from before, out of what the old phone had.
                val here = t.added + t.existing
                Line(theme, kindTitle(k), if (here == t.total || k == Kinds.SETTINGS) "$here" else s("{0} מתוך {1}", here, t.total), kindIcon(k))
            }
        }
        val before = result.values.sumOf { it.existing }
        val not = result.filterKeys { it != Kinds.SETTINGS }.values.sumOf { it.refused + it.failed }
        if (before > 0) Note(theme, s("{0} כבר היו בטלפון ולא נכנסו פעמיים.", before))
        if (not > 0) Note(theme, s("{0} לא עברו: קבצים שהטלפון לא תומך בהם, או שלא נקראו מהטלפון הישן.", not))
    }
}

private fun problemTitle(p: Receiver.Problem) = when (p) {
    Receiver.Problem.DISCONNECTED -> s("החיבור נותק")
    Receiver.Problem.NO_ROUTE -> s("לא נפתח חיבור")
    Receiver.Problem.NO_BLUETOOTH -> s("הבלוטות' לא נדלק")
    Receiver.Problem.REFUSED -> s("הטלפון הישן לא אישר")
    Receiver.Problem.NO_CABLE -> s("הכבל לא מתאים")
    Receiver.Problem.NOTHING -> s("לא נמצא מה להעביר")
}

private fun problemText(p: Receiver.Problem) = when (p) {
    Receiver.Problem.DISCONNECTED -> s("מה שהגיע נשמר. ניסיון נוסף ימשיך מהמקום שבו זה נעצר.")
    Receiver.Problem.NO_ROUTE -> s("חברו את הטלפון ל-Wi-Fi, או נסו שוב כדי לפתוח רשת בין שני הטלפונים.")
    Receiver.Problem.NO_BLUETOOTH -> s("הפעילו אותו בהגדרות ונסו שוב.")
    Receiver.Problem.REFUSED -> s("אשרו בשני הטלפונים את הבקשה שמופיעה, ונסו שוב. אם לא מופיעה בקשה, בחרו דרך אחרת.")
    Receiver.Problem.NO_CABLE -> s("נסו כבל USB-C אחר שמעביר גם נתונים, או בחרו דרך אחרת.")
    Receiver.Problem.NOTHING -> s("בדקו את השלבים בטלפון הישן ונסו שוב, או בחרו דרך אחרת.")
}
