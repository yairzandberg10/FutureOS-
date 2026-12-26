package com.future.messages

import com.future.sharednav.i18n.tr
import com.future.sharednav.components.FutureButton

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import com.future.messages.data.Conversation
import com.future.messages.data.SmsRepository
import com.future.sharednav.theme.ThemeClient
import com.future.messages.ui.screens.ComposeScreen
import com.future.messages.ui.screens.ConversationListScreen
import com.future.messages.ui.screens.GroupComposeScreen
import com.future.messages.ui.screens.MessageThreadScreen
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.mutedTextColor
import com.future.messages.ui.theme.MessagesTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// הרשאות ליבה - בלעדיהן האפליקציה לא יכולה לתפקד בכלל, ולכן חוסמות שימוש.
private val CORE_PERMISSIONS = listOf(
    android.Manifest.permission.SEND_SMS,
    android.Manifest.permission.READ_SMS,
    android.Manifest.permission.RECEIVE_SMS
)

// הרשאות משלימות - בלעדיהן חלק מהתכונות נחלשות (שם איש קשר, התראות, חיוג
// ישיר ממקש CALL) אבל האפליקציה עדיין עובדת. לא חוסמות את המסך הראשי.
private val OPTIONAL_PERMISSIONS = buildList {
    add(android.Manifest.permission.READ_CONTACTS)
    add(android.Manifest.permission.CALL_PHONE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(android.Manifest.permission.POST_NOTIFICATIONS)
    }
}

private val REQUIRED_PERMISSIONS = CORE_PERMISSIONS + OPTIONAL_PERMISSIONS

private const val MAX_PREFILL_BODY = 5000

// השהיית איחוד שינויים מה-ContentObserver של SMS/MMS לפני טעינה מחדש.
private const val OBSERVER_DEBOUNCE_MS = 400L

class MainActivity : ComponentActivity() {
    // המכשיר האמיתי הוא מקלדת T9 בלבד בלי מסך מגע - מבטלים קלט מגע לגמרי כדי
    // שההתנהגות תישאר תואמת לחומרה האמיתית. לא פוגע בניווט/הפעלה במקשים -
    // dispatchKeyEvent הוא נתיב נפרד לגמרי מ-dispatchTouchEvent.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean = true

    // מספר הטלפון של השיחה הממוקדת ברשימה הראשית כרגע - מתעדכן מ-Compose
    // (ראו onFocused ב-ConversationListScreen) ונקרא כאן, ברמת ה-Activity/View,
    // כי מקש החיוג הפיזי (KEYCODE_CALL) מגיע ל-onKeyDown ולא ל-onKeyEvent של
    // Compose. null כשלא ברשימת השיחות (למשל בתוך שיחה ספציפית) כדי שהמקש לא
    // יחייג בטעות למספר ישן מרשימה שכבר לא מוצגת.
    var focusedConversationPhone: String? = null

    /**
     * נמען (וטקסט) מ-Intent של sms:/smsto: - "שלח הודעה" מאנשי קשר/חייגן/שיחה
     * ולחיצה על התראה. קודם ה-Intent לא נקרא בכלל: Messages נפתחה ברשימה והמספר
     * אבד, והמשתמש נאלץ לחפש את השיחה בעצמו.
     */
    val pendingSendTo = mutableStateOf<Pair<String, String>?>(null)

    private fun readSendTo(intent: Intent?) {
        val data = intent?.data ?: return
        if (intent.action != Intent.ACTION_SENDTO && intent.action != Intent.ACTION_VIEW) return
        if (data.scheme?.lowercase() !in setOf("sms", "smsto", "mms", "mmsto")) return
        val (address, bodyFromUri) = com.future.messages.data.SmsTarget.parse(data.schemeSpecificPart.orEmpty())
        val body = intent.getStringExtra("sms_body")
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: bodyFromUri
        // מגיע מכל אפליקציה: אורך סביר, לא מגה-בייט של טקסט שנתקע בשדה הכתיבה
        pendingSendTo.value = address.take(200) to body.take(MAX_PREFILL_BODY)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readSendTo(intent)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_CALL) {
            val phone = focusedConversationPhone
            if (phone != null) {
                val hasCallPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                    this, android.Manifest.permission.CALL_PHONE
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                // חיוג ישיר רק למספר רגיל. כתובת שולח עם * או # (למשל "*21*...#") היא קוד
                // MMI - חיוג ישיר שלה היה מפעיל פעולה ברשת (כמו הפניית שיחות) בלחיצה אחת.
                val plainNumber = phone.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }
                val action = if (hasCallPermission && plainNumber) Intent.ACTION_CALL else Intent.ACTION_DIAL
                startActivity(Intent(action, Uri.fromParts("tel", phone, null)))
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readSendTo(intent)
        // צ'אט RCS - לא עושה כלום כשאין הרשאת IMS (כלומר מחוץ לתמונת מערכת).
        com.future.messages.rcs.RcsService.start(this)
        // צ'אט FutureOS - מעדכן מפתחות/טוקן ומושך מה שהצטבר. לא עושה כלום בלי Firebase.
        com.future.messages.chat.FutureChat.refreshRegistration(this)
        com.future.messages.chat.ChatService.start(this)
        setContent {
            var sharedTheme by remember { mutableStateOf(ThemeClient.getTheme(this)) }
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        sharedTheme = ThemeClient.getTheme(this@MainActivity)
                        // צ'אט: האזנה חיה בזמן שהמסך פתוח ("מקליד...", קבלות).
                        com.future.messages.chat.FutureChat.attach(this@MainActivity)
                    } else if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                        com.future.messages.chat.FutureChat.detach()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            MessagesTheme(isDarkMode = sharedTheme.isDarkMode, accentColor = Color(sharedTheme.primaryColor)) {
                MessagesApp(theme = FutureTheme(isDarkMode = sharedTheme.isDarkMode, accentColor = Color(sharedTheme.primaryColor)))
            }
        }
    }
}

private sealed class MessagesScreen {
    object List : MessagesScreen()
    data class Thread(
        val conversation: Conversation,
        val draftText: String = "",
        val draftImageUri: Uri? = null
    ) : MessagesScreen()
    data class Compose(val forwardText: String = "", val forwardImageUri: Uri? = null) : MessagesScreen()
    object GroupCompose : MessagesScreen()
    object ChatSetup : MessagesScreen()
}

@Composable
fun MessagesApp(theme: FutureTheme) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? MainActivity
    val repository = remember { SmsRepository(context) }

    fun hasCorePermissions(): Boolean = CORE_PERMISSIONS.all {
        androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    var hasPermissions by remember { mutableStateOf(hasCorePermissions()) }
    var isDefaultSmsApp by remember {
        mutableStateOf(Telephony.Sms.getDefaultSmsPackage(context) == context.packageName)
    }

    // נדחה עם "אל תשאל שוב": המערכת לא תציג את הבקשה שוב, ולכן המסך מציע את הגדרות האפליקציה.
    var permissionDeniedForever by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // גם אם הרשאה משלימה (אנשי קשר/התראות) נדחתה, ממשיכים - היא לא חוסמת שימוש.
        hasPermissions = hasCorePermissions()
        permissionDeniedForever = !hasPermissions && activity != null &&
            CORE_PERMISSIONS.none { activity.shouldShowRequestPermissionRationale(it) }
    }
    // חזרה מהגדרות האפליקציה (או מכל מקום אחר) בודקת שוב את ההרשאות.
    val resumeOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(resumeOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) hasPermissions = hasCorePermissions()
        }
        resumeOwner.lifecycle.addObserver(observer)
        onDispose { resumeOwner.lifecycle.removeObserver(observer) }
    }
    val defaultAppLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefaultSmsApp = Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
    }

    LaunchedEffect(Unit) {
        if (!hasPermissions) {
            permissionLauncher.launch(REQUIRED_PERMISSIONS.toTypedArray())
        }
    }

    var screen by remember { mutableStateOf<MessagesScreen>(MessagesScreen.List) }
    var conversations by remember { mutableStateOf<List<Conversation>>(emptyList()) }
    var messages by remember { mutableStateOf<List<com.future.messages.data.Message>>(emptyList()) }
    var isLoadingConversations by remember { mutableStateOf(true) }
    var conversationsLoadFailed by remember { mutableStateOf(false) }

    // כל גישה ל-content://sms היא I/O אמיתי: getConversations סורקת את כל
    // התיבה, ו-getMessages/deleteThread/sendMessage פונים לספק. עד כה הן נקראו
    // ישירות מה-main dispatcher (LaunchedEffect, callback של לחיצה, BackHandler) -
    // בתיבה עם כמה אלפי הודעות זה ANR ודאי. כל קריאה עוברת כאן דרך
    // Dispatchers.IO, ורק השמת ה-state חוזרת ל-main.
    val ioScope = rememberCoroutineScope()
    // נשמר גם אחרי שחוזרים ל-List - כדי שהפוקוס יחזור לשיחה שממנה נכנסנו,
    // לא תמיד לשורה הראשונה ברשימה.
    var lastSelectedThreadId by remember { mutableStateOf<Long?>(null) }
    val archiveStore = remember { com.future.messages.data.ArchiveStore(context) }
    var archivedThreadIds by remember { mutableStateOf(archiveStore.archivedIds()) }
    var showingArchive by remember { mutableStateOf(false) }

    var conversationsJob by remember { mutableStateOf<Job?>(null) }
    // silent: רענון ברקע (הודעה חדשה הגיעה) - בלי מצב "טוען" שמהבהב על הרשימה.
    fun refreshConversations(silent: Boolean = false) {
        if (!hasPermissions) return
        conversationsJob?.cancel()
        conversationsJob = ioScope.launch {
            if (!silent) isLoadingConversations = true
            conversations = withContext(Dispatchers.IO) {
                if (!silent) {
                    repository.repairFutureIncomingDates()
                    repository.failStaleOutgoing()
                }
                // רענון חדש ביטל את זה בזמן התיקון - לא מריצים את השאילתה הכבדה לחינם.
                ensureActive()
                repository.getConversations()
            }
            conversationsLoadFailed = repository.lastConversationsFailed
            isLoadingConversations = false
        }
    }

    // טעינה חדשה מבטלת את הקודמת: תוצאה ישנה (ContentObserver מהיר) לא דורסת את החדשה.
    var messagesJob by remember { mutableStateOf<Job?>(null) }
    // שליחה קבוצתית רצה - לחיצה כפולה על "שלח" לא שולחת שוב לכל הנמענים.
    var groupSending by remember { mutableStateOf(false) }
    // כל טעינה עוברת כאן, ורק לשיחה שעל המסך: קודם פתיחת שיחה ורענון אחרי שליחה לא היו חלק
    // מהביטול, וטעינה איטית של שיחה אחת הופיעה בתוך שיחה אחרת שנפתחה אחריה.
    fun loadMessages(threadId: Long, markRead: Boolean = false) {
        if ((screen as? MessagesScreen.Thread)?.conversation?.threadId != threadId) return
        messagesJob?.cancel()
        messagesJob = ioScope.launch {
            messages = withContext(Dispatchers.IO) {
                if (markRead) repository.markThreadRead(threadId)
                repository.getMessages(threadId)
            }
        }
    }

    BackHandler(enabled = screen !is MessagesScreen.List) {
        if (screen is MessagesScreen.Thread) refreshConversations()
        screen = MessagesScreen.List
    }

    LaunchedEffect(hasPermissions, isDefaultSmsApp) {
        if (hasPermissions && isDefaultSmsApp) refreshConversations()
    }

    // sms:/smsto: - פותחים ישר את השיחה עם הנמען (נוצרת אם אין), עם הטקסט כטיוטה.
    // כמה נמענים או בלי מספר - מסך הודעה חדשה.
    val sendTo = activity?.pendingSendTo?.value
    LaunchedEffect(sendTo, hasPermissions, isDefaultSmsApp) {
        val (address, body) = sendTo ?: return@LaunchedEffect
        if (!hasPermissions || !isDefaultSmsApp) return@LaunchedEffect
        // מתאפס רק אחרי שהמסך נקבע: האיפוס משנה את המפתח של ה-effect הזה ומבטל אותו, וקודם זה
        // קרה לפעמים לפני שהשיחה נפתחה (לחיצה על התראה השאירה את המסך הקודם)
        if (address.isBlank() || com.future.messages.data.SmsTarget.isGroup(address)) {
            screen = MessagesScreen.Compose(forwardText = body)
            activity?.pendingSendTo?.value = null
            return@LaunchedEffect
        }
        val conversation = withContext(Dispatchers.IO) {
            runCatching {
                val threadId = Telephony.Threads.getOrCreateThreadId(context, address)
                com.future.messages.data.Conversation(threadId, repository.resolveContact(address), "", 0L, 0)
            }.getOrNull()
        }
        if (conversation == null) {
            screen = MessagesScreen.Compose(forwardText = body)
            activity?.pendingSendTo?.value = null
            return@LaunchedEffect
        }
        lastSelectedThreadId = conversation.threadId
        messages = emptyList()
        screen = MessagesScreen.Thread(conversation, draftText = body)
        loadMessages(conversation.threadId, markRead = true)
        activity?.pendingSendTo?.value = null
    }

    when {
        !hasPermissions -> PermissionRequiredScreen(
            theme = theme,
            deniedForever = permissionDeniedForever,
            onRequest = { permissionLauncher.launch(REQUIRED_PERMISSIONS.toTypedArray()) },
            onOpenSettings = {
                runCatching {
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }
            },
        )
        !isDefaultSmsApp -> DefaultAppRequiredScreen(theme) {
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
            intent.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.packageName)
            defaultAppLauncher.launch(intent)
        }
        // המסך נמסר כמצב ולא נקרא מהמשתנה: שיחה שיוצאת באנימציה ממשיכה לצייר
        // את השיחה שלה. המפתח הוא סוג המסך, כך שעדכון באותו מסך לא מנפיש אותו מחדש.
        else -> com.future.sharednav.components.AnimatedScreenHost(
            targetState = screen,
            depthOf = { if (it is MessagesScreen.List) 0 else 1 },
            contentKey = { it::class },
        ) { current -> when (current) {
            is MessagesScreen.List -> {
                // הודעה שמגיעה (SMS, MMS או צ'אט) בזמן שהרשימה פתוחה: הרשימה נטענת מחדש
                // והשיחה קופצת לראש. בלי זה הרשימה התעדכנה רק אחרי יציאה וכניסה.
                DisposableEffect(Unit) {
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    // debounce: שליחת MMS (או כמה SMS ברצף) מייצרת עשרות onChange. במקום
                    // שאילתה מלאה לכל אחד - רענון אחד, 400ms אחרי השינוי האחרון.
                    val refreshRunnable = Runnable { refreshConversations(silent = true) }
                    val observer = object : android.database.ContentObserver(handler) {
                        override fun onChange(selfChange: Boolean) {
                            handler.removeCallbacks(refreshRunnable)
                            handler.postDelayed(refreshRunnable, OBSERVER_DEBOUNCE_MS)
                        }
                    }
                    context.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
                    context.contentResolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer)
                    onDispose {
                        handler.removeCallbacks(refreshRunnable)
                        context.contentResolver.unregisterContentObserver(observer)
                    }
                }
                ConversationListScreen(
                conversations = conversations,
                theme = theme,
                isLoading = isLoadingConversations,
                loadFailed = conversationsLoadFailed,
                onRetry = { refreshConversations() },
                onConversationClick = { conversation ->
                    lastSelectedThreadId = conversation.threadId
                    messages = emptyList()
                    screen = MessagesScreen.Thread(conversation)
                    loadMessages(conversation.threadId, markRead = true)
                },
                onComposeClick = { screen = MessagesScreen.Compose() },
                onGroupComposeClick = { screen = MessagesScreen.GroupCompose },
                onChatSetupClick = { screen = MessagesScreen.ChatSetup },
                onCallConversation = { conversation ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", conversation.contact.phoneNumber, null))) }
                },
                onAddToContacts = { conversation ->
                    val intent = Intent(Intent.ACTION_INSERT).apply {
                        type = android.provider.ContactsContract.Contacts.CONTENT_TYPE
                        putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, conversation.contact.phoneNumber)
                    }
                    runCatching { context.startActivity(intent) }
                },
                onDeleteConversation = { conversation ->
                    ioScope.launch {
                        val deleted = withContext(Dispatchers.IO) { repository.deleteThread(conversation.threadId) }
                        if (!deleted) {
                            android.widget.Toast.makeText(context, tr("מחיקת השיחה נכשלה"), android.widget.Toast.LENGTH_SHORT).show()
                        } else if (conversation.threadId in archivedThreadIds) {
                            // שיחה שנמחקה לא נשארת ברשימת הארכיון
                            archivedThreadIds = archiveStore.setArchived(conversation.threadId, false)
                        }
                        refreshConversations()
                    }
                },
                onFocusedConversationChanged = { phone -> activity?.focusedConversationPhone = phone },
                lastSelectedThreadId = lastSelectedThreadId,
                archivedThreadIds = archivedThreadIds,
                showingArchive = showingArchive,
                onShowArchive = { showingArchive = it },
                onToggleArchive = { conversation ->
                    val archive = conversation.threadId !in archivedThreadIds
                    archivedThreadIds = archiveStore.setArchived(conversation.threadId, archive)
                    android.widget.Toast.makeText(
                        context,
                        if (archive) tr("השיחה הועברה לארכיון") else tr("השיחה הוצאה מהארכיון"),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                },
                onMarkAllRead = {
                    val unread = conversations.filter { it.unreadCount > 0 }.map { it.threadId }
                    ioScope.launch {
                        withContext(Dispatchers.IO) { unread.forEach { repository.markThreadRead(it) } }
                        refreshConversations()
                    }
                },
            )
            }
            is MessagesScreen.Thread -> {
                // סטטוס השליחה (SENDING/SENT/FAILED) מתעדכן אסינכרונית ע"י
                // SmsSentReceiver/MmsSentReceiver אחרי שהמסך הזה כבר נטען, והודעה
                // נכנסת יכולה להגיע בזמן שהשיחה פתוחה - בלי ContentObserver על
                // הספק, ה-UI היה נשאר תקוע על "שולח..." או מפספס הודעות נכנסות
                // עד חזרה/כניסה מחדש למסך.
                // השיחה נחשבת "פתוחה" רק כשהמשתמש באמת רואה אותה: האפליקציה בחזית והטלפון לא נעול
                // (מסך הנעילה הוא חלון מעל, והאפליקציה שמתחתיו נשארת בחזית). קודם מספיק היה שהמסך
                // נשאר פתוח ברקע - והשולח קיבל "נקרא" על הודעה שאף אחד לא ראה.
                LaunchedEffect(current.conversation.threadId) {
                    val threadId = current.conversation.threadId
                    resumeOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                        while (withContext(Dispatchers.IO) { com.future.messages.data.DeviceLock.isSecured(context) }) {
                            kotlinx.coroutines.delay(1_000)
                        }
                        try {
                            com.future.messages.chat.FutureChat.openThreadId = threadId
                            withContext(Dispatchers.IO) {
                                com.future.messages.receiver.SmsDeliverReceiver.cancelForThread(context, threadId)
                                if (repository.hasUnreadIncoming(threadId)) repository.markThreadRead(threadId)
                            }
                            kotlinx.coroutines.awaitCancellation()
                        } finally {
                            if (com.future.messages.chat.FutureChat.openThreadId == threadId) {
                                com.future.messages.chat.FutureChat.openThreadId = null
                            }
                        }
                    }
                }
                DisposableEffect(current.conversation.threadId) {
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    // debounce כמו ברשימה: רצף שינויים (סטטוס שליחה, חלקי MMS) = טעינה אחת.
                    val reloadRunnable = Runnable {
                        val threadId = current.conversation.threadId
                        loadMessages(threadId)
                        // הודעה שהגיעה לשיחה הפתוחה (והמסך בחזית) נקראת מיד, כולל אישור קריאה לשולח.
                        // markThreadRead מעדכן רק READ=0 - אחרי העדכון אין שינוי נוסף ואין לולאה.
                        if (com.future.messages.chat.FutureChat.openThreadId == threadId) {
                            ioScope.launch(Dispatchers.IO) {
                                if (repository.hasUnreadIncoming(threadId) && !com.future.messages.data.DeviceLock.isSecured(context)) {
                                    repository.markThreadRead(threadId)
                                }
                            }
                        }
                    }
                    val observer = object : android.database.ContentObserver(handler) {
                        override fun onChange(selfChange: Boolean) {
                            handler.removeCallbacks(reloadRunnable)
                            handler.postDelayed(reloadRunnable, OBSERVER_DEBOUNCE_MS)
                        }
                    }
                    context.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
                    context.contentResolver.registerContentObserver(Telephony.Mms.CONTENT_URI, true, observer)
                    onDispose {
                        handler.removeCallbacks(reloadRunnable)
                        context.contentResolver.unregisterContentObserver(observer)
                    }
                }
                MessageThreadScreen(
                conversation = current.conversation,
                messages = messages,
                theme = theme,
                initialDraftText = current.draftText,
                initialDraftImageUri = current.draftImageUri,
                onResendMessage = { message ->
                    // שליחה חוזרת של הודעה שנכשלה: נשלחת כהודעה חדשה, ורק אחרי שהמערכת קיבלה אותה
                    // השורה הישנה נמחקת. בסדר ההפוך התמונה של ה-MMS נמחקה לפני שנקראה, וכישלון
                    // נוסף מחק את ההודעה לגמרי.
                    ioScope.launch {
                        val sent = withContext(Dispatchers.IO) {
                            val imageUri = message.imageUri
                            val ok = if (imageUri != null) {
                                repository.sendMmsMessage(current.conversation.contact.phoneNumber, message.text, imageUri)
                            } else {
                                repository.sendMessage(current.conversation.contact.phoneNumber, message.text) != null
                            }
                            if (ok && !repository.deleteMessage(message)) null else ok
                        }
                        if (sent == null) {
                            android.widget.Toast.makeText(context, "מחיקת ההודעה הנכשלת נכשלה", android.widget.Toast.LENGTH_SHORT).show()
                        } else if (!sent) {
                            android.widget.Toast.makeText(context, tr("שליחת ההודעה נכשלה"), android.widget.Toast.LENGTH_SHORT).show()
                        }
                        loadMessages(current.conversation.threadId)
                    }
                },
                onSendAsSms = { ask ->
                    // המשתמש אישר: ההודעה שנכשלה בצ'אט נשלחת כ-SMS (השורה כבר רשומה כנכשלת).
                    ioScope.launch {
                        withContext(Dispatchers.IO) { repository.sendSmsAfterChatFailure(ask.smsId, ask.address, ask.text) }
                        loadMessages(current.conversation.threadId)
                    }
                },
                onBack = {
                    refreshConversations()
                    screen = MessagesScreen.List
                },
                onSend = { text, imageUri, onDone -> ioScope.launch {
                    // אין יותר Toast על הצלחה - בועת ההודעה עצמה מציגה "שולח.../✓ נשלח/
                    // ⚠ נכשל" בזמן אמת (ראו MessageStatus). Toast נשאר רק לכישלון מיידי
                    // (לפני שיש בכלל שורה בהיסטוריה להראות עליה סטטוס).
                    val dispatchedOk = withContext(Dispatchers.IO) {
                        if (imageUri != null) {
                            repository.sendMmsMessage(current.conversation.contact.phoneNumber, text, imageUri)
                        } else {
                            repository.sendMessage(current.conversation.contact.phoneNumber, text) != null
                        }
                    }
                    if (!dispatchedOk) {
                        val message = if (imageUri != null) tr("שליחת ה-MMS נכשלה") else tr("שליחת ההודעה נכשלה")
                        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
                    }
                    onDone(dispatchedOk)
                    loadMessages(current.conversation.threadId)
                } },
                onCall = {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", current.conversation.contact.phoneNumber, null))
                    runCatching { context.startActivity(intent) }
                },
                onDeleteMessage = { message ->
                    ioScope.launch {
                        val deleted = withContext(Dispatchers.IO) { repository.deleteMessage(message) }
                        if (!deleted) {
                            android.widget.Toast.makeText(context, tr("מחיקת ההודעה נכשלה"), android.widget.Toast.LENGTH_SHORT).show()
                        }
                        loadMessages(current.conversation.threadId)
                    }
                },
                onForwardMessage = { message ->
                    screen = MessagesScreen.Compose(forwardText = message.text, forwardImageUri = message.imageUri)
                }
                )
            }
            is MessagesScreen.Compose -> ComposeScreen(
                theme = theme,
                repository = repository,
                initialImageUri = current.forwardImageUri,
                onCancel = { screen = MessagesScreen.List },
                onStart = { contact, imageUri ->
                    ioScope.launch {
                        val threadId = withContext(Dispatchers.IO) {
                            Telephony.Threads.getOrCreateThreadId(context, contact.phoneNumber)
                        }
                        val conversation = Conversation(
                            threadId = threadId,
                            contact = contact,
                            lastMessageText = "",
                            lastMessageTimestamp = System.currentTimeMillis(),
                            unreadCount = 0
                        )
                        messages = withContext(Dispatchers.IO) { repository.getMessages(threadId) }
                        screen = MessagesScreen.Thread(
                            conversation,
                            draftText = current.forwardText,
                            draftImageUri = imageUri
                        )
                    }
                }
            )
            is MessagesScreen.ChatSetup -> com.future.messages.ui.screens.ChatSetupScreen(
                theme = theme,
                onBack = { screen = MessagesScreen.List },
            )
            is MessagesScreen.GroupCompose -> GroupComposeScreen(
                theme = theme,
                repository = repository,
                onCancel = { screen = MessagesScreen.List },
                onSend = { contacts, text -> if (!groupSending) { groupSending = true; ioScope.launch {
                    // "הודעה קבוצתית" בטלפוניית SMS אמיתית פירושה שליחת אותה הודעה
                    // כ-SMS נפרד לכל נמען (אין MMS-קבוצתי-אמיתי סטנדרטי חוצה-ספקים) -
                    // כל נמען מקבל thread רגיל משלו, בדיוק כמו שיחה ישירה איתו.
                    val failures = withContext(Dispatchers.IO) {
                        contacts.count { repository.sendMessage(it.phoneNumber, text) == null }
                    }
                    val summary = if (failures == 0) {
                        tr("ההודעה נשלחה ל-{0} אנשי קשר", contacts.size)
                    } else {
                        tr("נכשלה שליחה ל-{0} מתוך {1} אנשי קשר", failures, contacts.size)
                    }
                    android.widget.Toast.makeText(context, summary, android.widget.Toast.LENGTH_SHORT).show()
                    groupSending = false
                    refreshConversations()
                    screen = MessagesScreen.List
                } } }
            )
        } }
    }
}

@Composable
private fun PermissionRequiredScreen(
    theme: FutureTheme,
    deniedForever: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text(tr("כדי להשתמש בהודעות, יש לאשר הרשאות SMS ואנשי קשר"), color = theme.textColor, textAlign = TextAlign.Center)
                if (deniedForever) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("ההרשאה נדחתה. אפשר לאשר אותה בהגדרות האפליקציה", color = theme.mutedTextColor, textAlign = TextAlign.Center)
                }
                Spacer(modifier = Modifier.height(16.dp))
                if (deniedForever) {
                    FutureButton("פתח הגדרות", theme, onOpenSettings, focusRequester = focusRequester)
                } else {
                    FutureButton(tr("אשר הרשאות"), theme, onRequest, focusRequester = focusRequester)
                }
            }
        }
    }
}

@Composable
private fun DefaultAppRequiredScreen(theme: FutureTheme, onRequest: () -> Unit) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text("צריך להגדיר את \"הודעות\" כאפליקציית ברירת המחדל למסרונים", color = theme.textColor, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(16.dp))
                FutureButton(tr("הגדר כברירת מחדל"), theme, onRequest, focusRequester = focusRequester)
            }
        }
    }
}
