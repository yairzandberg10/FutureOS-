package com.future.messages.ui

import android.Manifest
import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.future.messages.data.Chat
import com.future.messages.data.Contact
import com.future.messages.data.Inbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(chatOn: Boolean, onOpen: (String) -> Unit, onNew: () -> Unit, onSettings: () -> Unit, onSetup: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chats by produceState<List<Chat>?>(null) {
        Inbox.changes(context).collect { value = withContext(Dispatchers.IO) { Inbox.chats(context) } }
    }
    var deleting by remember { mutableStateOf<Chat?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar("הודעות") { IconAction(Icons.Rounded.Settings, "הגדרות", onClick = onSettings) }
            if (!chatOn) Notice("הצ'אט כבוי. הודעות יישלחו כ-SMS.", "אימות המספר", onSetup)
            when {
                chats == null -> Unit
                chats!!.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(40.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Chat, null, tint = Ink.Muted)
                    Text("אין עדיין שיחות", style = Type.Row, modifier = Modifier.padding(top = 14.dp))
                    Text("כתבו למספר שגם בו מותקנת האפליקציה.", style = Type.Small, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                }
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(chats!!, key = { it.threadId }) { chat ->
                        Row(
                            Modifier.fillMaxWidth().combinedClickable(onLongClickLabel = "מחיקת השיחה", onLongClick = { deleting = chat }) { onOpen(chat.address) }
                                .heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Avatar(chat.name)
                            Column(Modifier.weight(1f)) {
                                Text(ltr(chat.name), style = Type.Row, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val last = if (chat.last.text.isEmpty() && chat.last.image != null) "תמונה" else chat.last.text
                                Text(
                                    if (chat.last.mine) "אני: $last" else last, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = if (chat.unread > 0) Type.Small.copy(color = Ink.Text, fontWeight = FontWeight.Medium) else Type.Small,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(whenShort(context, chat.last.time), style = Type.Tiny)
                                if (chat.unread > 0) Box(
                                    Modifier.clip(CircleShape).background(Ink.Mine).widthIn(min = 22.dp).heightIn(min = 22.dp).padding(horizontal = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) { Text("${chat.unread}", style = Type.Tiny.copy(color = Color.White, fontWeight = FontWeight.Bold)) }
                            }
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = onNew, containerColor = Ink.Mine, contentColor = Color.White, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).semantics { contentDescription = "שיחה חדשה" },
        ) { Icon(Icons.Rounded.Edit, null) }
    }

    deleting?.let { chat ->
        Ask(
            "למחוק את השיחה?", "ההודעות עם ${ltr(chat.name)} יימחקו מהטלפון הזה בלבד.", yes = "מחיקה", onNo = { deleting = null },
        ) {
            deleting = null
            scope.launch(Dispatchers.IO) { Inbox.deleteChat(context, chat.threadId) }
        }
    }
}

@Composable
fun Notice(text: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Ink.Surface).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = Type.Small, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        if (action != null) Text(
            action, style = Type.Small.copy(color = Ink.Red, fontWeight = FontWeight.Bold),
            modifier = Modifier.clickable(onClick = onAction).padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}

fun whenShort(context: Context, time: Long): String = when {
    DateUtils.isToday(time) -> DateFormat.getTimeFormat(context).format(time)
    else -> DateFormat.format("d.M", time).toString()
}

@Composable
fun NewChatScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var allowed by remember { mutableStateOf(Inbox.contactsAllowed(context)) }
    val focus = remember { FocusRequester() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; Inbox.forgetNames() }
    val contacts by produceState(emptyList<Contact>(), allowed) { value = withContext(Dispatchers.IO) { Inbox.contacts(context) } }
    val number = query.trim().takeIf { q -> q.count(Char::isDigit) >= 9 && q.all { it.isDigit() || it in "+-() " } }
    val digits = query.filter(Char::isDigit)
    val shown = contacts.filter {
        query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) || (digits.length >= 2 && digits in it.phone.filter(Char::isDigit))
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        TopBar("שיחה חדשה", onBack = onBack)
        Field(
            query, { query = it }, if (allowed) "שם או מספר טלפון" else "מספר טלפון", Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
            number = !allowed || query.firstOrNull()?.let { it.isDigit() || it == '+' } == true,
            keyboard = KeyboardOptions(keyboardType = if (allowed) KeyboardType.Text else KeyboardType.Phone, imeAction = ImeAction.Go),
            actions = KeyboardActions(onGo = { number?.let(onOpen) }),
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 10.dp)) {
            if (number != null) item {
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(number) }.heightIn(min = 68.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) { Avatar(""); Text("כתיבה אל ${ltr(number)}", style = Type.Row) }
            }
            if (!allowed) item {
                Box(Modifier.padding(16.dp)) { BigButton("הצגת אנשי הקשר", quiet = true) { ask.launch(Manifest.permission.READ_CONTACTS) } }
            }
            items(shown) { contact ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(contact.phone) }.heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Avatar(contact.name)
                    Column {
                        Text(ltr(contact.name), style = Type.Row, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ltr(contact.phone), style = Type.Small)
                    }
                }
            }
        }
    }
}
