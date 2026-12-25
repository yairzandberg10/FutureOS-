package com.future.messages.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.future.messages.chat.ChatStore
import com.future.messages.chat.FutureChat
import com.future.messages.data.Inbox
import com.future.messages.data.LocalMessages
import com.future.messages.data.Msg
import com.future.messages.data.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ThreadScreen(address: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatState by FutureChat.state.collectAsStateWithLifecycle()
    val typing by FutureChat.typing.collectAsStateWithLifecycle()
    val peersChanged by FutureChat.peersChanged.collectAsStateWithLifecycle()
    val smsAsk by FutureChat.smsFallbackAsk.collectAsStateWithLifecycle()

    val threadId by produceState(-1L, address) { value = withContext(Dispatchers.IO) { LocalMessages.threadIdFor(context, address) } }
    val name by produceState(address, address) { value = withContext(Dispatchers.IO) { Inbox.nameOf(context, address) } }
    val messages by produceState<List<Msg>?>(null, threadId) {
        if (threadId < 0) return@produceState
        Inbox.changes(context).collect { value = withContext(Dispatchers.IO) { Inbox.messages(context, threadId) } }
    }
    var text by rememberSaveable(address) { mutableStateOf("") }
    var picked by remember(address) { mutableStateOf<Uri?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf<Msg?>(null) }
    var imageFailed by remember { mutableStateOf(false) }
    var peer by remember(address) { mutableStateOf<FutureChat.PeerState?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) picked = it }

    // מצב הצ'אט מול המספר הזה. עד שהוא מאומת בודקים שוב, כי הטלפון השני יכול להירשם עכשיו.
    LaunchedEffect(address, chatState, peersChanged, attempt) {
        if (chatState != FutureChat.State.ACTIVE) return@LaunchedEffect
        while (true) {
            peer = withContext(Dispatchers.IO) { FutureChat.connect(context, address) }
            delay(if (peer == FutureChat.PeerState.CHAT) 15_000 else 6_000)
        }
    }
    // השיחה פתוחה: מה שמגיע נקרא מיד, בלי התראה
    LifecycleResumeEffect(threadId) {
        if (threadId >= 0) {
            FutureChat.openThreadId = threadId
            Alerts.clear(context, threadId)
            scope.launch(Dispatchers.IO) { Inbox.markRead(context, threadId) }
        }
        onPauseOrDispose { if (FutureChat.openThreadId == threadId) FutureChat.openThreadId = null }
    }

    val isTyping = remember(typing) { FutureChat.isTyping(context, address) }
    val connected = peer == FutureChat.PeerState.CHAT
    Column(Modifier.fillMaxSize()) {
        TopBar(
            name, onBack = onBack,
            subtitle = when {
                isTyping -> "בהקלדה…"
                chatState != FutureChat.State.ACTIVE -> "SMS"
                peer == null -> " "
                connected -> "צ'אט מוצפן"
                peer == FutureChat.PeerState.CONNECTING -> "מתחברים לצ'אט…"
                peer == FutureChat.PeerState.OFFLINE -> "אין אינטרנט"
                else -> "SMS"
            },
        )
        if (chatState == FutureChat.State.ACTIVE) when (peer) {
            FutureChat.PeerState.CONNECTING -> Notice(
                "נשלח SMS כדי לאמת את המספר. פתחו את האפליקציה גם בטלפון השני. בינתיים הודעות יוצאות כ-SMS.", "ניסיון נוסף",
            ) {
                scope.launch(Dispatchers.IO) {
                    FutureChat.e164(context, address)?.let { ChatStore.get(context).removeHandshakeOut(it) }
                    attempt++
                }
            }
            FutureChat.PeerState.NOT_FOUND -> Notice("המספר הזה עוד לא בצ'אט. הודעות יוצאות כ-SMS.", null) {}
            FutureChat.PeerState.OFFLINE -> Notice("אין חיבור לאינטרנט. הודעות יוצאות כ-SMS.", null) {}
            else -> Unit
        }
        Messages(
            messages.orEmpty(), Modifier.weight(1f),
            onImage = { viewing = it }, onLong = { chosen = it },
            onFailed = { scope.launch(Dispatchers.IO) { if (it.image == null) Inbox.retry(context, address, it) } },
        )
        picked?.let { uri ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Picture(uri, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), ContentScale.Crop, 400)
                Text("התמונה מוכנה לשליחה", style = Type.Small, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                IconAction(Icons.Rounded.Close, "הסרת התמונה") { picked = null }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // תמונות עוברות רק בצ'אט
            IconAction(Icons.Rounded.Image, "תמונה", enabled = connected) {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            Field(
                text, { text = it; if (it.isNotEmpty()) FutureChat.onTyping(context, address) }, if (connected) "הודעה" else "הודעת SMS",
                Modifier.weight(1f), lines = 5, keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            IconAction(Icons.AutoMirrored.Rounded.Send, "שליחה", tint = Color.White, background = Ink.Mine, enabled = text.isNotBlank() || picked != null) {
                val body = text.trim()
                val image = picked
                text = ""; picked = null
                scope.launch(Dispatchers.IO) {
                    if (image != null) Inbox.sendImage(context, address, body, image) { imageFailed = true }
                    else Inbox.send(context, address, body)
                }
            }
        }
    }

    viewing?.let { path -> Viewer(path) { viewing = null } }
    chosen?.let { message ->
        Ask("למחוק את ההודעה?", "היא תימחק מהטלפון הזה בלבד.", yes = "מחיקה", onNo = { chosen = null }) {
            chosen = null
            scope.launch(Dispatchers.IO) { Inbox.deleteMessage(context, message) }
        }
    }
    if (imageFailed) Ask(
        "התמונה לא נשלחה", "בדקו שיש אינטרנט בטלפון הזה, ונסו שוב.", yes = "הבנתי", no = "סגירה", onNo = { imageFailed = false },
    ) { imageFailed = false }
    smsAsk?.let { ask ->
        Ask(
            "ההודעה לא נשלחה בצ'אט", "אפשר לשלוח אותה כ-SMS רגיל, בעלות של SMS.", yes = "שליחה כ-SMS", onNo = FutureChat::clearSmsFallbackAsk,
        ) {
            FutureChat.clearSmsFallbackAsk()
            scope.launch(Dispatchers.IO) { Inbox.sendAsSms(context, ask) }
        }
    }
}

@Composable
private fun Messages(
    messages: List<Msg>, modifier: Modifier, onImage: (String) -> Unit, onLong: (Msg) -> Unit, onFailed: (Msg) -> Unit,
) {
    val list = rememberLazyListState()
    val newest = messages.lastOrNull()?.id
    LaunchedEffect(newest) { if (newest != null) list.animateScrollToItem(0) }
    // מלמטה למעלה: ההודעה האחרונה תמיד מעל שדה הכתיבה, גם כשהמקלדת עולה
    LazyColumn(modifier.fillMaxWidth(), state = list, reverseLayout = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        val shown = messages.asReversed()
        itemsIndexed(shown, key = { _, m -> m.id }) { i, message ->
            val older = shown.getOrNull(i + 1)
            Column(Modifier.fillMaxWidth()) {
                if (older == null || !sameDay(older.time, message.time)) Text(
                    dayName(message.time), style = Type.Tiny, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
                )
                Bubble(message, onImage, onLong, onFailed, Modifier.align(if (message.mine) Alignment.End else Alignment.Start))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(message: Msg, onImage: (String) -> Unit, onLong: (Msg) -> Unit, onFailed: (Msg) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val fill = if (!message.mine) Ink.Surface else if (message.viaChat) Ink.Mine else Ink.Raised
    Column(modifier.padding(vertical = 3.dp), horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp)).background(fill)
                .combinedClickable(onLongClickLabel = "מחיקת ההודעה", onLongClick = { onLong(message) }) {
                    if (message.image != null) onImage(message.image) else if (message.status == Status.FAILED) onFailed(message)
                },
        ) {
            if (message.image != null) Picture(
                Uri.fromFile(File(message.image)), Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 320.dp), ContentScale.Crop, 900, "תמונה",
            )
            if (message.text.isNotEmpty()) Text(message.text, style = Type.Body, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(DateFormat.getTimeFormat(context).format(message.time), style = Type.Tiny)
            val status = when (message.status) {
                Status.SENDING -> "בשליחה" to Icons.Rounded.Schedule
                Status.SENT -> "נשלחה" to Icons.Rounded.Done
                Status.DELIVERED -> "נמסרה" to Icons.Rounded.DoneAll
                Status.READ -> "נקראה" to Icons.Rounded.DoneAll
                Status.FAILED -> "לא נשלחה. לחצו כדי לנסות שוב" to Icons.Rounded.ErrorOutline
                null -> null
            }
            if (status != null) {
                val color = if (message.status == Status.READ || message.status == Status.FAILED) Ink.Red else Ink.Muted
                Icon(status.second, null, tint = color, modifier = Modifier.size(16.dp))
                Text(status.first, style = Type.Tiny.copy(color = if (message.status == Status.FAILED) Ink.Red else Ink.Muted))
            }
            if (!message.viaChat) Text("SMS", style = Type.Tiny)
        }
    }
}

@Composable
private fun Picture(uri: Uri, modifier: Modifier, scale: ContentScale, maxSide: Int, label: String? = null) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val source = if (uri.scheme == "file") ImageDecoder.createSource(File(uri.path!!)) else ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val factor = maxSide.toFloat() / maxOf(info.size.width, info.size.height)
                    if (factor < 1f) decoder.setTargetSize((info.size.width * factor).toInt().coerceAtLeast(1), (info.size.height * factor).toInt().coerceAtLeast(1))
                }
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), label, modifier, contentScale = scale) } ?: Box(modifier.background(Ink.Raised))
}

/** תמונה במסך מלא: צביטה מגדילה, הכפתור או מקש החזרה סוגרים. */
@Composable
private fun Viewer(path: String, onClose: () -> Unit) {
    // המקלדת לא מכסה את התמונה
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectTransformGestures { _, pan, change, _ ->
            zoom = (zoom * change).coerceIn(1f, 6f)
            shift = if (zoom == 1f) Offset.Zero else shift + pan
        }
    }) {
        Picture(
            Uri.fromFile(File(path)),
            Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y }
                .semantics { contentDescription = "תמונה במסך מלא" },
            ContentScale.Fit, 2048,
        )
        Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { IconAction(Icons.Rounded.Close, "סגירה", background = Ink.Surface, onClick = onClose) }
    }
}

private fun sameDay(a: Long, b: Long): Boolean = DateFormat.format("yyyyMMdd", a) == DateFormat.format("yyyyMMdd", b)

private fun dayName(time: Long): String = when {
    DateUtils.isToday(time) -> "היום"
    DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> "אתמול"
    else -> DateFormat.format("d.M.yyyy", time).toString()
}
