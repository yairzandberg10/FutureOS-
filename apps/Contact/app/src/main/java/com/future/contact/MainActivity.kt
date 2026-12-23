package com.future.contact

import com.future.sharednav.i18n.tr
import com.future.sharednav.systemui.StatusBarInset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import com.future.contact.data.Contact
import com.future.contact.data.ContactSort
import com.future.contact.data.ContactsRepository
import com.future.contact.ui.ContactActions
import com.future.contact.ui.ContactDetailScreen
import com.future.contact.ui.ContactsListScreen
import com.future.contact.ui.ContactsTab
import com.future.sharednav.components.AnimatedScreenHost
import com.future.sharednav.components.FutureBottomNav
import com.future.sharednav.components.FutureNavItem
import com.future.sharednav.components.FutureSnackbarHost
import com.future.sharednav.components.rememberFutureSnackbarState
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.share.FutureShare
import com.future.sharednav.theme.FutureMaterialTheme
import com.future.sharednav.theme.rememberFutureTheme
import com.future.sharednav.widget.FutureContentWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    // המכשיר הוא מקלדת בלי מסך מגע - מבטלים קלט מגע, המקשים עוברים בנתיב נפרד.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val repository = remember { ContactsRepository(this) }
            val theme = rememberFutureTheme()
            val scope = rememberCoroutineScope()
            val snackbar = rememberFutureSnackbarState()
            val prefs = remember { getSharedPreferences("contacts_ui", MODE_PRIVATE) }

            var hasPermission by remember { mutableStateOf(repository.hasContactsPermission()) }
            var sort by remember {
                mutableStateOf(ContactSort.entries.firstOrNull { it.name == prefs.getString("sort", null) } ?: ContactSort.FIRST_NAME)
            }
            var contacts by remember { mutableStateOf(listOf<Contact>()) }
            // נשמרים גם אם התהליך נהרג בזמן שהגלריה פתוחה (אפליקציה אחרת)
            var tab by rememberSaveable { mutableStateOf(ContactsTab.CONTACTS) }
            var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
            var lastSelectedContactId by rememberSaveable { mutableStateOf<String?>(null) }
            var photoTargetId by rememberSaveable { mutableStateOf<String?>(null) }
            var pendingCall by rememberSaveable { mutableStateOf<String?>(null) }
            // "הוסף לאנשי קשר" מהחייגן/מההודעות (ACTION_INSERT) - עורך אנשי הקשר של
            // המערכת מושבת במכשיר, אז הוא נפתח כאן כדיאלוג עם המספר מוכן.
            var insertNumber by rememberSaveable {
                val insert = intent?.takeIf { it.action == Intent.ACTION_INSERT }
                // הכוונה נצרכת פעם אחת: בלי זה סיבוב מסך או שחזור היו פותחים את הדיאלוג שוב.
                // רק כוונת INSERT: החלפת כוונת הפתיחה הרגילה שוברת את הסגירה בבדיקות.
                if (insert != null) setIntent(Intent(this@MainActivity, MainActivity::class.java))
                mutableStateOf(insert?.let {
                    // INSERT חשוף לכל אפליקציה: רק תווי מספר טלפון, ובאורך סביר
                    com.future.contact.logic.ContactLogic.sanitizeInsertNumber(
                        it.getStringExtra(ContactsContract.Intents.Insert.PHONE)
                    )
                })
            }

            // כתיבה (חסימה, תמונה, שמירה, מחיקה) - הרשאה נפרדת מהקריאה. מי שאישר
            // רק קריאה בגרסה קודמת לא התבקש אף פעם לכתיבה, וכל פעולה נכשלה בשקט.
            var pendingWrite by remember { mutableStateOf<(() -> Unit)?>(null) }
            val writePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                val action = pendingWrite
                pendingWrite = null
                if (granted) action?.invoke() else snackbar.show(tr("נדרשת הרשאה לעריכת אנשי קשר"))
            }
            fun withWrite(action: () -> Unit) {
                if (repository.hasWritePermission()) action()
                else {
                    pendingWrite = action
                    writePermission.launch(Manifest.permission.WRITE_CONTACTS)
                }
            }

            var reloadJob by remember { mutableStateOf<Job?>(null) }
            fun reload() {
                if (!hasPermission) return
                // טעינה חדשה מבטלת את הקודמת, כדי שתוצאה ישנה (מיון ישן) לא תדרוס את החדשה
                reloadJob?.cancel()
                reloadJob = scope.launch { contacts = withContext(Dispatchers.IO) { repository.getAllContacts(sort) } }
            }
            // אחרי כתיבה (מועדף, חסימה, מחיקה...) גם הווידג'ט במסך הבית מתעדכן, לא רק בעוד 30 דקות
            fun reloadAfterWrite() {
                reload()
                FutureContentWidget.refresh(this@MainActivity, ContactWidgetProvider::class.java)
            }

            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
                hasPermission = results[Manifest.permission.READ_CONTACTS] == true || repository.hasContactsPermission()
                reload()
            }
            val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                pendingCall?.let { number -> placeCall(number, direct = granted) }
                pendingCall = null
            }
            // בחירת תמונה מהגלריה של FutureOS (PICK), ואם אין - מכל בורר תמונות.
            val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                // בורר זר יכול להחזיר file:// לקובץ פרטי שלנו - רק content:// של מישהו אחר
                val uri = result.data?.data?.takeIf { it.scheme == "content" && it.authority?.startsWith(packageName) != true }
                val targetId = photoTargetId
                photoTargetId = null
                if (uri != null && targetId != null) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { repository.setPhoto(targetId, uri) }
                        snackbar.show(if (ok) tr("התמונה עודכנה") else tr("לא ניתן לשמור את התמונה"))
                        reload()
                    }
                }
            }

            LaunchedEffect(hasPermission, sort) { reload() }
            // מי שכבר אישר קריאה מקבל עכשיו גם את בקשת הכתיבה, פעם אחת בפתיחה.
            // הדגל נשמר: אחרי סירוב או סיבוב מסך הבקשה לא חוזרת (withWrite מבקש שוב רק בפעולה בפועל).
            var writeAsked by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(hasPermission) {
                if (hasPermission && !writeAsked && !repository.hasWritePermission()) {
                    writeAsked = true
                    writePermission.launch(Manifest.permission.WRITE_CONTACTS)
                }
            }

            val selected = contacts.firstOrNull { it.id == selectedId }
            BackHandler(enabled = selected != null) { selectedId = null }
            // BACK מהרשימה סוגר את האפליקציה לגמרי: אחרת (אנדרואיד 12+) המשימה רק יורדת לרקע
            // וכניסה מחדש מציגה את הכרטיס האחרון. מטפלים פנימיים (חיפוש) נרשמים אחרי הזה ולכן קודמים לו.
            BackHandler(enabled = selected == null) { finish() }

            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                // ה-ON_RESUME הראשון מגיע מיד עם הרישום, כש-LaunchedEffect(hasPermission, sort)
                // כבר טוען - בלי זה כל פתיחה טענה את כל אנשי הקשר פעמיים. (אם ההרשאה
                // השתנתה, ה-LaunchedEffect טוען שוב בעצמו.)
                var firstResume = true
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        // הרשאה שאושרה מחוץ לאפליקציה (בהגדרות) נקלטת כאן, לא רק בתשובת בקשה בתוך האפליקציה
                        hasPermission = repository.hasContactsPermission()
                        if (firstResume) firstResume = false else reload()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val actions = remember {
                ContactActions(
                    call = { number ->
                        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                            placeCall(number, direct = true)
                        } else {
                            pendingCall = number
                            callPermission.launch(Manifest.permission.CALL_PHONE)
                        }
                    },
                    message = { number ->
                        runCatching {
                            startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { snackbar.show(tr("אין אפליקציית הודעות")) }
                    },
                    share = { contact ->
                        val vcard = repository.vcardUri(contact)
                        val send = if (vcard != null) {
                            Intent(Intent.ACTION_SEND)
                                .setType(ContactsContract.Contacts.CONTENT_VCARD_TYPE)
                                .putExtra(Intent.EXTRA_STREAM, vcard)
                                .putExtra(Intent.EXTRA_SUBJECT, contact.name)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } else {
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, (listOf(contact.name) + contact.phoneNumbers).joinToString("\n"))
                        }
                        FutureShare.open(this@MainActivity, send, tr("שיתוף איש קשר"))
                    },
                    pickPhoto = { contact -> withWrite {
                        photoTargetId = contact.id
                        val gallery = Intent(Intent.ACTION_PICK).setType("image/*").setPackage("com.future.gallery")
                        val any = Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                        val intent = if (gallery.resolveActivity(packageManager) != null) gallery else any
                        runCatching { photoPicker.launch(intent) }.onFailure {
                            photoTargetId = null
                            snackbar.show(tr("אין אפליקציה לבחירת תמונה"))
                        }
                    } },
                    removePhoto = { contact -> withWrite {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repository.removePhoto(contact.id) }
                            snackbar.show(if (ok) tr("התמונה הוסרה") else tr("לא ניתן להסיר את התמונה"))
                            reloadAfterWrite()
                        }
                    } },
                    toggleFavorite = { contact -> withWrite {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repository.setFavorite(contact.id, !contact.isFavorite) }
                            snackbar.show(
                                when {
                                    !ok -> "לא ניתן לשנות את המועדפים"
                                    contact.isFavorite -> tr("הוסר מהמועדפים")
                                    else -> tr("נוסף למועדפים")
                                }
                            )
                            reloadAfterWrite()
                        }
                    } },
                    toggleBlocked = { contact -> withWrite {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repository.setBlocked(contact, !contact.isBlocked) }
                            snackbar.show(
                                when {
                                    !ok -> tr("לא ניתן לשנות את החסימה")
                                    contact.isBlocked -> tr("החסימה בוטלה")
                                    else -> tr("{0} נחסם", contact.name)
                                }
                            )
                            reloadAfterWrite()
                        }
                    } },
                    delete = { contact -> withWrite {
                        // הפוקוס חוזר לשורה הסמוכה (אחרי איש הקשר, ואם הוא אחרון - לפניו) ולא לראש המסך
                        val inTab = com.future.contact.logic.ContactLogic.contactsInTab(contacts, favoritesOnly = tab == ContactsTab.FAVORITES)
                        if (inTab.any { it.id == contact.id }) {
                            lastSelectedContactId = com.future.contact.logic.ContactLogic.neighborAfterRemoval(inTab, contact.id)
                        }
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repository.deleteContact(contact.id) }
                            if (ok) {
                                if (selectedId == contact.id) selectedId = null
                                snackbar.show(tr("איש הקשר נמחק"))
                            } else {
                                snackbar.show(tr("לא ניתן למחוק את איש הקשר"))
                            }
                            reloadAfterWrite()
                        }
                    } },
                    add = { name, number -> withWrite {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { repository.addContact(name, number) }
                            snackbar.show(if (ok) tr("{0} נוסף", name) else tr("לא ניתן לשמור"))
                            reloadAfterWrite()
                        }
                    } },
                    setSort = { option ->
                        sort = option
                        prefs.edit().putString("sort", option.name).apply()
                        snackbar.show("ממוין לפי ${option.label}")
                    },
                    withWrite = { action -> withWrite(action) },
                    notify = { snackbar.show(it) },
                )
            }

            FutureMaterialTheme(theme) {
                Surface(modifier = Modifier.fillMaxSize(), color = theme.backgroundColor) {
                    // ריווח קטן - הכותרות (אנשי קשר/אני/איש קשר) ישבו מתחת לשורת המצב.
                    Box(modifier = Modifier.fillMaxSize().padding(top = StatusBarInset.TITLE_GAP_DP.dp)) {
                        // איש הקשר נמסר כמצב: הכרטיס שיוצא באנימציה ממשיך לצייר את שלו.
                        AnimatedScreenHost(
                            targetState = selected,
                            depthOf = { if (it == null) 0 else 1 },
                            contentKey = { it?.id },
                        ) { current ->
                            if (current != null) {
                                ContactDetailScreen(contact = current, theme = theme, actions = actions, onBack = { selectedId = null })
                            } else {
                                ContactsHome(
                                    tab = tab,
                                    onTab = { tab = it },
                                    contacts = contacts,
                                    hasPermission = hasPermission,
                                    sortLabel = sort.label,
                                    theme = theme,
                                    actions = actions,
                                    onRequestPermission = {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                                    },
                                    onContactClick = { selectedId = it.id; lastSelectedContactId = it.id },
                                    lastSelectedContactId = lastSelectedContactId,
                                )
                            }
                        }
                        FutureSnackbarHost(snackbar, theme)
                    }
                    insertNumber?.let { number ->
                        com.future.contact.ui.AddContactDialog(
                            theme = theme,
                            initialNumber = number,
                            onDismiss = { insertNumber = null },
                            onSave = { name, phone ->
                                insertNumber = null
                                actions.add(name, phone)
                            },
                        )
                    }
                }
            }
        }
    }

    private fun placeCall(number: String, direct: Boolean) {
        // Uri.fromParts: "#" במספר ("*31#050...") נחתך קודם כ-fragment וחויג מספר אחר.
        // קוד MMI (* / #) לא מחויג ישירות - נפתח בחייגן לאישור.
        val plain = number.all { it.isDigit() || it in "+ -()" }
        val action = if (direct && plain) Intent.ACTION_CALL else Intent.ACTION_DIAL
        runCatching { startActivity(Intent(action, Uri.fromParts("tel", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** הלשונית הנבחרת + הסרגל התחתון. ימינה/שמאלה מחליפים לשונית כשאין לאן לזוז בתוכה. */
@androidx.compose.runtime.Composable
private fun ContactsHome(
    tab: ContactsTab,
    onTab: (ContactsTab) -> Unit,
    contacts: List<Contact>,
    hasPermission: Boolean,
    sortLabel: String,
    theme: com.future.sharednav.theme.FutureTheme,
    actions: ContactActions,
    onRequestPermission: () -> Unit,
    onContactClick: (Contact) -> Unit,
    lastSelectedContactId: String?,
) {
    val focusManager = LocalFocusManager.current
    val tabs = ContactsTab.entries
    Column(
        modifier = Modifier.fillMaxSize().onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            val direction = when (event.key) {
                Key.DirectionRight -> FocusDirection.Right
                Key.DirectionLeft -> FocusDirection.Left
                else -> return@onKeyEvent false
            }
            if (focusManager.moveFocus(direction)) return@onKeyEvent true
            // RTL: ימינה - הלשונית הקודמת, שמאלה - הבאה.
            val next = tab.ordinal + if (event.key == Key.DirectionRight) -1 else 1
            if (next in tabs.indices) {
                onTab(tabs[next])
                true
            } else false
        }
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedScreenHost(targetState = tab, depthOf = { 0 }) { shownTab ->
                if (shownTab == ContactsTab.ME) {
                    com.future.contact.ui.MyProfileScreen(theme = theme)
                } else ContactsListScreen(
                    tab = shownTab,
                    contacts = contacts,
                    hasPermission = hasPermission,
                    sortLabel = sortLabel,
                    theme = theme,
                    actions = actions,
                    onRequestPermission = onRequestPermission,
                    onContactClick = onContactClick,
                    lastSelectedContactId = lastSelectedContactId,
                )
            }
        }
        FutureBottomNav(
            items = listOf(
                FutureNavItem(tr("מועדפים"), FutureIcons.Star),
                FutureNavItem(tr("אנשי קשר"), FutureIcons.Contacts),
                FutureNavItem(tr("אני"), FutureIcons.Person),
            ),
            selectedIndex = tab.ordinal,
            theme = theme,
        )
    }
}
