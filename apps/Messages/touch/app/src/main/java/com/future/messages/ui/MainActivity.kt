package com.future.messages.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.future.messages.chat.FutureChat
import com.future.messages.chat.SmsInbox
import com.future.messages.chat.SmsOut
import com.future.messages.data.Inbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** שיחה שנפתחה מהתראה. */
    private var openAddress by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        FutureChat.init(this)
        FutureChat.refreshRegistration(this)
        if (savedInstanceState == null) readIntent(intent)
        lifecycleScope.launch(Dispatchers.IO) { Inbox.failStale(applicationContext) }
        setContent {
            MessagesTheme {
                Box(Modifier.fillMaxSize().background(Ink.Background).safeDrawingPadding()) {
                    App(openAddress) { openAddress = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    // רק ההתראות שלנו שולחות את זה. הפעילות פתוחה לכולם (LAUNCHER), ולכן רק מספר, באורך סביר.
    private fun readIntent(intent: Intent) {
        if (intent.action != ACTION_OPEN) return
        openAddress = intent.getStringExtra(EXTRA_ADDRESS)?.takeIf { a -> a.length in 3..20 && a.all { it.isDigit() || it == '+' } }
    }

    override fun onResume() {
        super.onResume()
        SmsInbox.seen(this)
        FutureChat.attach(this)
    }

    override fun onPause() {
        FutureChat.detach()
        SmsInbox.seen(this)
        super.onPause()
    }

    companion object {
        const val ACTION_OPEN = "com.future.messages.touch.OPEN"
        const val EXTRA_ADDRESS = "address"
    }
}

private sealed interface Screen {
    data object Chats : Screen
    data object NewChat : Screen
    data object Settings : Screen
    data class Thread(val address: String) : Screen
}

@Composable
private fun App(openAddress: String?, opened: () -> Unit) {
    val context = LocalContext.current
    val state by FutureChat.state.collectAsStateWithLifecycle()
    val byHand by SmsOut.byHand.collectAsStateWithLifecycle()
    val stack = remember { mutableStateListOf<Screen>(Screen.Chats) }
    // מי שלא רוצה לאמת עכשיו יכול להיכנס ולהסתכל, והצ'אט נשאר כבוי
    var skipped by remember { mutableStateOf(false) }

    LaunchedEffect(openAddress) {
        if (openAddress != null) {
            stack.clear(); stack.add(Screen.Chats); stack.add(Screen.Thread(openAddress))
            opened()
        }
    }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    BackHandler(enabled = stack.size > 1, onBack = back)

    if (state != FutureChat.State.ACTIVE && !skipped) {
        SetupScreen(onSkip = { skipped = true })
    } else when (val screen = stack.last()) {
        Screen.Chats -> ChatsScreen(
            chatOn = state == FutureChat.State.ACTIVE,
            onOpen = { stack.add(Screen.Thread(it)) }, onNew = { stack.add(Screen.NewChat) },
            onSettings = { stack.add(Screen.Settings) }, onSetup = { skipped = false },
        )
        Screen.NewChat -> NewChatScreen(onBack = back) { address -> stack.removeAt(stack.lastIndex); stack.add(Screen.Thread(address)) }
        Screen.Settings -> SettingsScreen(onBack = back, onSetup = { skipped = false; back() })
        is Screen.Thread -> ThreadScreen(screen.address, onBack = back)
    }

    byHand?.let { sms ->
        Ask(
            title = "צריך לשלוח SMS אחד",
            text = "אין לאפליקציה אישור לשלוח SMS. ההודעה תיפתח מוכנה באפליקציית ההודעות של הטלפון, אל ${ltr(sms.phone)}. שולחים אותה בלי לשנות כלום, וחוזרים לכאן.",
            yes = "פתיחת ההודעה", onNo = SmsOut::dropByHand, onYes = { SmsOut.openByHand(context) },
        )
    }
}
