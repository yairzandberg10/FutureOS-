package com.future.contact.ui

import com.future.sharednav.i18n.tr

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.contact.data.Contact
import com.future.contact.data.ContactDetails
import com.future.contact.data.ContactsRepository
import com.future.contact.logic.ContactLogic
import com.future.sharednav.components.ConfirmDialog
import com.future.sharednav.components.EmptyState
import com.future.sharednav.components.FutureAvatar
import com.future.sharednav.components.FutureButton
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.components.FutureCard
import com.future.sharednav.components.FutureDialog
import com.future.sharednav.components.FutureDivider
import com.future.sharednav.components.FutureFormField
import com.future.sharednav.components.FutureListItem
import com.future.sharednav.components.FutureMenuRow
import com.future.sharednav.components.FutureOptionsMenu
import com.future.sharednav.components.FutureSectionHeader
import com.future.sharednav.components.FutureSettingItem
import com.future.sharednav.components.FutureTextField
import com.future.sharednav.components.ScreenTopBar
import com.future.sharednav.components.TopBarIconButton
import com.future.sharednav.focus.RowListScrollContext
import com.future.sharednav.focus.escapeTextFieldFocusTrap
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.nav.digitForKey
import com.future.sharednav.nav.onOptionsKeyPress
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureTransitions
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.favoriteColor
import com.future.sharednav.theme.mutedTextColor
import com.future.sharednav.theme.rememberFutureType
import com.future.sharednav.theme.subtleTextColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** שלוש הלשוניות בסרגל התחתון, בסדר RTL (הראשונה מימין). "אני" החליפה את
 * "חסומים" - חסומים מופיעים ברשימה הרגילה עם סימן חסימה. */
enum class ContactsTab(val title: String) { FAVORITES(tr("מועדפים")), CONTACTS(tr("אנשי קשר")), ME(tr("אני")) }

/** פעולות על איש קשר - MainActivity מממש (Intent-ים, הרשאות, בוחר תמונות). */
class ContactActions(
    val call: (String) -> Unit,
    val message: (String) -> Unit,
    val share: (Contact) -> Unit,
    val pickPhoto: (Contact) -> Unit,
    val removePhoto: (Contact) -> Unit,
    val toggleFavorite: (Contact) -> Unit,
    val toggleBlocked: (Contact) -> Unit,
    val delete: (Contact) -> Unit,
    val add: (name: String, number: String) -> Unit,
    val setSort: (com.future.contact.data.ContactSort) -> Unit,
    /** מריץ פעולת כתיבה אחרי שהרשאת WRITE_CONTACTS אושרה (מבקש אותה אם צריך). */
    val withWrite: (() -> Unit) -> Unit,
    /** הודעה קצרה על המסך הראשי (snackbar), גם מתוך מסך הפרטים. */
    val notify: (String) -> Unit,
)

/**
 * רשימת אנשי הקשר של לשונית אחת: כותרת עם כפתור חיפוש שנפתח לשדה, רשימה
 * (T9 מהספרות גם בלי לפתוח את השדה), ומקש Options לפעולות.
 */
@Composable
fun ContactsListScreen(
    tab: ContactsTab,
    contacts: List<Contact>,
    hasPermission: Boolean,
    sortLabel: String,
    theme: FutureTheme,
    actions: ContactActions,
    onRequestPermission: () -> Unit,
    onContactClick: (Contact) -> Unit,
    lastSelectedContactId: String?,
) {
    var searchOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var t9Query by remember { mutableStateOf("") }
    var focusedContact by remember { mutableStateOf<Contact?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Contact?>(null) }
    var adding by remember { mutableStateOf(false) }

    onOptionsKeyPress { if (pendingDelete == null && !adding) menuOpen = !menuOpen }
    BackHandler(enabled = searchOpen || t9Query.isNotEmpty()) {
        searchOpen = false
        searchText = ""
        t9Query = ""
    }
    LaunchedEffect(t9Query) {
        if (t9Query.isNotEmpty()) {
            delay(2500)
            t9Query = ""
        }
    }

    val inTab = remember(contacts, tab) {
        ContactLogic.contactsInTab(contacts, favoritesOnly = tab == ContactsTab.FAVORITES)
    }
    val shown = remember(inTab, searchText, t9Query) {
        ContactLogic.filterContacts(inTab, searchText, t9Query)
    }

    val rowFocus = remember { mutableMapOf<String, FocusRequester>() }
    fun focusFor(id: String) = rowFocus.getOrPut(id) { FocusRequester() }
    // מוחקים requesters של אנשי קשר שנעלמו (מחיקה / טעינה מחדש) - המפה לא גדלה בלי גבול
    LaunchedEffect(inTab) { rowFocus.keys.retainAll(inTab.map { it.id }.toSet()) }
    // השורה הממוקדת נעלמה (מחיקה מתפריט Options או סינון): הפוקוס עובר לשורה שנכנסה לאותו מקום,
    // ולא קופץ לכפתור החיפוש בראש המסך
    var lastFocusedIndex by remember { mutableStateOf(0) }
    val shownIds = remember(shown) { shown.map { it.id } }
    LaunchedEffect(shownIds) {
        val gone = focusedContact?.let { it.id !in shownIds } == true
        if (gone && !searchOpen && shownIds.isNotEmpty()) {
            runCatching { focusFor(shownIds[lastFocusedIndex.coerceIn(0, shownIds.size - 1)]).requestFocus() }
        }
    }
    val searchButtonFocus = remember { FocusRequester() }
    val addButtonFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(hasPermission, tab, inTab.isEmpty()) {
        val target = inTab.firstOrNull { it.id == lastSelectedContactId } ?: inTab.firstOrNull()
        if (target == null) {
            runCatching {
                if (tab == ContactsTab.CONTACTS && hasPermission) addButtonFocus.requestFocus()
                else searchButtonFocus.requestFocus()
            }
            return@LaunchedEffect
        }
        // שורות של LazyColumn נבנות רק בשלב ה-layout, אחרי ה-effect הזה: בקשת פוקוס
        // מיידית נכשלה בשקט והלשונית נשארה בלי פוקוס, כלומר בלי ספרות ובלי ימינה/שמאלה.
        focusedContact = null
        repeat(FOCUS_ATTEMPTS) { attempt ->
            withFrameNanos { }
            if (focusedContact != null) return@LaunchedEffect
            val index = shown.indexOfFirst { it.id == target.id }
            if (attempt == 0 && index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                listState.scrollToItem(index)
            }
            runCatching { focusFor(target.id).requestFocus() }
        }
    }

    val type = rememberFutureType()
    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(theme.backgroundColor)
                .onKeyEvent { event ->
                    if (searchOpen || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    digitForKey(event.key)?.let {
                        t9Query += it
                        return@onKeyEvent true
                    }
                    if ((event.key == Key.Backspace || event.key == Key.Delete) && t9Query.isNotEmpty()) {
                        t9Query = t9Query.dropLast(1)
                        true
                    } else false
                }
        ) {
            // כותרת: שם הלשונית וכפתור חיפוש, שנפתח לשדה חיפוש ברוחב מלא.
            AnimatedContent(targetState = searchOpen, transitionSpec = { FutureTransitions.appear() }, label = "searchHeader") { open ->
                if (open) {
                    FutureTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        theme = theme,
                        placeholder = tr("חיפוש ב{0}", tab.title),
                        autoFocus = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingLg, vertical = FutureDimens.spacingMd).escapeTextFieldFocusTrap(),
                        leading = { Icon(FutureIcons.Search, contentDescription = null, tint = theme.mutedTextColor, modifier = Modifier.size(FutureDimens.iconMenuRow)) },
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = FutureDimens.spacingLg, vertical = FutureDimens.spacingMd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tab.title, fontSize = type.screenTitle, fontWeight = FutureTypography.weightBold, color = theme.textColor, modifier = Modifier.weight(1f))
                        TopBarIconButton(FutureIcons.Search, tr("חיפוש"), theme.textColor, theme.accentColor, { searchOpen = true }, focusRequester = searchButtonFocus)
                    }
                }
            }
            // כפתור ראשי ברוחב מלא - קודם הוספת איש קשר הייתה רק בתפריט Options.
            if (tab == ContactsTab.CONTACTS && hasPermission && !searchOpen) {
                FutureButton(
                    tr("איש קשר חדש"),
                    theme,
                    { adding = true },
                    fillMaxWidth = true,
                    focusRequester = addButtonFocus,
                    modifier = Modifier.padding(horizontal = FutureDimens.screenPadding).padding(bottom = FutureDimens.spacingSm),
                )
            }
            if (t9Query.isNotEmpty() && !searchOpen) {
                Text(
                    tr("{0} · {1} תוצאות", t9Query, shown.size),
                    color = theme.mutedTextColor,
                    fontSize = type.summary,
                    modifier = Modifier.padding(horizontal = FutureDimens.spacingXl, vertical = FutureDimens.spacingXs),
                )
            }

            when {
                !hasPermission -> Column(
                    modifier = Modifier.fillMaxSize().padding(FutureDimens.spacingXxl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(tr("כדי להציג אנשי קשר צריך לאשר הרשאה"), color = theme.mutedTextColor, fontSize = type.bodyLarge, textAlign = TextAlign.Center)
                    FutureButton(tr("אשר הרשאה"), theme, onRequestPermission, modifier = Modifier.padding(top = FutureDimens.spacingLg))
                }
                inTab.isEmpty() -> EmptyState(
                    icon = when (tab) {
                        ContactsTab.FAVORITES -> FutureIcons.Star
                        ContactsTab.CONTACTS -> FutureIcons.Person
                        ContactsTab.ME -> FutureIcons.Person
                    },
                    title = when (tab) {
                        ContactsTab.FAVORITES -> tr("אין מועדפים")
                        ContactsTab.CONTACTS -> tr("אין אנשי קשר")
                        ContactsTab.ME -> tr("אין אנשי קשר")
                    },
                    subtitle = if (tab == ContactsTab.CONTACTS) tr("\"איש קשר חדש\" למעלה מוסיף") else null,
                    textColor = theme.textColor,
                )
                shown.isEmpty() -> EmptyState(icon = FutureIcons.SearchOff, title = tr("לא נמצאו תוצאות"), textColor = theme.textColor)
                else -> RowListScrollContext {
                    LazyColumn(state = listState, contentPadding = PaddingValues(start = FutureDimens.spacingMd, end = FutureDimens.spacingMd, top = FutureDimens.spacingXs, bottom = FutureDimens.spacingXl)) {
                        itemsIndexed(shown, key = { _, c -> c.id }) { _, contact ->
                            FutureListItem(
                                title = contact.name,
                                summary = contact.phoneNumbers.firstOrNull()?.let(::displayNumber),
                                theme = theme,
                                onClick = { onContactClick(contact) },
                                focusRequester = focusFor(contact.id),
                                modifier = Modifier.onFocusChanged {
                                    if (it.isFocused) {
                                        focusedContact = contact
                                        lastFocusedIndex = shown.indexOfFirst { c -> c.id == contact.id }.coerceAtLeast(0)
                                    }
                                },
                                leading = { FutureAvatar(theme = theme, name = contact.name, photoUri = contact.photoUri) },
                                trailing = {
                                    when {
                                        contact.isBlocked -> Icon(FutureIcons.Block, contentDescription = tr("חסום"), tint = theme.dangerColor, modifier = Modifier.size(FutureDimens.iconMenuRow))
                                        contact.isFavorite && tab != ContactsTab.FAVORITES -> Icon(FutureIcons.Star, contentDescription = tr("מועדף"), tint = theme.favoriteColor, modifier = Modifier.size(FutureDimens.iconMenuRow))
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (menuOpen) {
        // מהרשימה המעודכנת (לא האובייקט שנשמר בפוקוס): אחרי מועדף/חסימה הכותרת והמצב נכונים
        val target = focusedContact?.let { f -> shown.firstOrNull { it.id == f.id } }
        FutureOptionsMenu(theme = theme, onDismissRequest = { menuOpen = false }, header = target?.name ?: tab.title) {
            fun pick(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
            if (target != null) {
                // CT-D01: "שלח הודעה" ראשון - הפוקוס הראשון בתפריט לא יחייג ב-OK אחד
                target.phoneNumbers.firstOrNull()?.let { number ->
                    FutureMenuRow(tr("שלח הודעה"), FutureIcons.AutoMirrored.Chat, theme, pick { actions.message(number) })
                    FutureMenuRow(tr("התקשר"), FutureIcons.Call, theme, pick { actions.call(number) })
                }
                ContactMenuRows(target, theme, actions, onDelete = { pendingDelete = target }, pick = ::pick)
            }
            FutureMenuRow(tr("איש קשר חדש"), FutureIcons.PersonAdd, theme, pick { adding = true })
            FutureMenuRow("מיון לפי · $sortLabel", FutureIcons.AutoMirrored.Sort, theme, pick { sortMenuOpen = true })
            FutureMenuRow(tr("חיפוש"), FutureIcons.Search, theme, pick { searchOpen = true })
        }
    }
    // "מיון לפי" - תפריט משני עם כל האפשרויות, והנבחרת מסומנת.
    if (sortMenuOpen) {
        FutureOptionsMenu(theme = theme, onDismissRequest = { sortMenuOpen = false }, header = tr("מיון לפי")) {
            com.future.contact.data.ContactSort.entries.forEach { option ->
                FutureMenuRow(
                    option.label,
                    if (option.label == sortLabel) FutureIcons.Check else null,
                    theme,
                    { sortMenuOpen = false; actions.setSort(option) },
                )
            }
        }
    }
    pendingDelete?.let { contact ->
        ConfirmDialog(message = "למחוק את ${contact.name}?$SYNC_DELETE_NOTE", theme = theme, confirmLabel = tr("מחק"), onCancel = { pendingDelete = null }, onConfirm = {
            pendingDelete = null
            actions.delete(contact)
        })
    }
    if (adding) {
        AddContactDialog(theme = theme, onDismiss = { adding = false }, onSave = { name, number ->
            adding = false
            actions.add(name, number)
        })
    }
}

/** כמה פריימים מחכים שהשורה הראשונה תיבנה ותקבל פוקוס. */
private const val FOCUS_ATTEMPTS = 5

/** המחיקה חלה על כל החשבונות של איש הקשר, כולל חשבון מסונכרן (Google) ובמכשירים האחרים שלו. */
private const val SYNC_DELETE_NOTE = "\nהמחיקה חלה גם על חשבונות מסונכרנים."

/** מספר טלפון תקין לשמירה: תווי חיוג בלבד ולפחות 3 ספרות ("abc" נדחה). */
private fun isValidPhone(number: String): Boolean = ContactLogic.isValidPhone(number)

/** השורות של תפריט איש קשר שמשותפות לרשימה ולכרטיס. */
@Composable
private fun ContactMenuRows(contact: Contact, theme: FutureTheme, actions: ContactActions, onDelete: () -> Unit, pick: (() -> Unit) -> () -> Unit) {
    FutureMenuRow(
        if (contact.isFavorite) tr("הסר ממועדפים") else tr("הוסף למועדפים"),
        if (contact.isFavorite) FutureIcons.Star else FutureIcons.StarBorder,
        theme,
        pick { actions.toggleFavorite(contact) },
    )
    FutureMenuRow(tr("שתף איש קשר"), FutureIcons.Share, theme, pick { actions.share(contact) })
    FutureMenuRow(if (contact.photoUri == null) tr("הגדר תמונה") else tr("החלף תמונה"), FutureIcons.AddAPhoto, theme, pick { actions.pickPhoto(contact) })
    FutureMenuRow(if (contact.isBlocked) tr("בטל חסימה") else tr("חסום"), FutureIcons.Block, theme, pick { actions.toggleBlocked(contact) }, destructive = !contact.isBlocked)
    FutureMenuRow(tr("מחק איש קשר"), FutureIcons.Delete, theme, pick(onDelete), destructive = true)
}

/**
 * כרטיס איש קשר - אותו מבנה של כרטיס איש הקשר בחייגן (ui_kits/calls):
 * אווטאר גדול (עם התמונה), שם ומספר; כרטיס פעולות; פרטים; וכרטיס ניהול.
 */
@Composable
fun ContactDetailScreen(contact: Contact, theme: FutureTheme, actions: ContactActions, onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { ContactsRepository(context) }
    val scope = rememberCoroutineScope()
    val type = rememberFutureType()
    var details by remember(contact.id) { mutableStateOf(ContactDetails()) }
    // העריכה נפתחת רק אחרי שהפרטים נטענו - אחרת השדות מתחילים ריקים ושמירה מוחקת נתונים קיימים
    var detailsLoaded by remember(contact.id) { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }
    var pendingRemovePhoto by remember { mutableStateOf(false) }
    LaunchedEffect(contact.id) {
        details = withContext(Dispatchers.IO) { repository.getContactDetails(contact.id) }
        detailsLoaded = true
    }
    onOptionsKeyPress { if (!editing && !pendingDelete) menuOpen = !menuOpen }

    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val primary = contact.phoneNumbers.firstOrNull()

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Column(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            ScreenTopBar(title = tr("איש קשר"), textColor = theme.textColor, accentColor = theme.accentColor, onBack = onBack)
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = FutureDimens.spacingXl)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = FutureDimens.spacingMd, bottom = FutureDimens.spacingXl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm),
                ) {
                    FutureAvatar(theme = theme, name = contact.name, size = 88.dp, photoUri = contact.photoUri)
                    Text(contact.name, color = theme.textColor, fontSize = type.screenTitle, fontWeight = FutureTypography.weightBold, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = FutureDimens.screenPadding))
                    if (primary != null) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(displayNumber(primary), color = theme.mutedTextColor, fontSize = type.body)
                        }
                    }
                    if (contact.isBlocked) Text(tr("חסום"), color = theme.dangerColor, fontSize = type.summary)
                }

                FutureCard(theme = theme) {
                    if (contact.phoneNumbers.isEmpty()) {
                        FutureSettingItem(title = tr("אין מספר טלפון"), theme = theme, showChevron = false, onClick = null)
                    }
                    contact.phoneNumbers.forEachIndexed { index, number ->
                        if (index > 0) FutureDivider(theme = theme)
                        FutureSettingItem(
                            title = if (contact.phoneNumbers.size > 1) tr("התקשר · {0}", displayNumber(number)) else tr("התקשר"),
                            icon = FutureIcons.Call,
                            theme = theme,
                            showChevron = false,
                            onClick = { actions.call(number) },
                        )
                    }
                    if (primary != null) {
                        FutureDivider(theme = theme)
                        FutureSettingItem(title = tr("שלח הודעה"), icon = FutureIcons.AutoMirrored.Chat, theme = theme, showChevron = false, onClick = { actions.message(primary) })
                    }
                    FutureDivider(theme = theme)
                    FutureSettingItem(
                        title = if (contact.isFavorite) tr("הסר ממועדפים") else tr("הוסף למועדפים"),
                        icon = if (contact.isFavorite) FutureIcons.Star else FutureIcons.StarBorder,
                        theme = theme,
                        showChevron = false,
                        // CT-D01: הפוקוס הראשון על פעולה לא מזיקה - לא על "התקשר", שמחייג ב-OK אחד.
                        focusRequester = first,
                        onClick = { actions.toggleFavorite(contact) },
                    )
                }

                val info = listOfNotNull(
                    details.email.takeIf { it.isNotBlank() }?.let { FutureIcons.Email to it },
                    listOf(details.jobTitle, details.organization).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }?.let { FutureIcons.Business to it },
                    details.address.takeIf { it.isNotBlank() }?.let { FutureIcons.LocationOn to it },
                    details.notes.takeIf { it.isNotBlank() }?.let { FutureIcons.Description to it },
                )
                FutureSectionHeader(tr("פרטים"), theme)
                FutureCard(theme = theme) {
                    info.forEachIndexed { index, (icon, text) ->
                        if (index > 0) FutureDivider(theme = theme)
                        FutureSettingItem(title = text, icon = icon, theme = theme, showChevron = false, onClick = null)
                    }
                    if (info.isNotEmpty()) FutureDivider(theme = theme)
                    FutureSettingItem(title = tr("ערוך פרטים"), icon = FutureIcons.Edit, theme = theme, onClick = { if (detailsLoaded) editing = true })
                }

                FutureSectionHeader(tr("ניהול"), theme)
                FutureCard(theme = theme) {
                    FutureSettingItem(title = tr("שתף איש קשר"), icon = FutureIcons.Share, theme = theme, showChevron = false, onClick = { actions.share(contact) })
                    FutureDivider(theme = theme)
                    FutureSettingItem(
                        title = if (contact.photoUri == null) tr("הגדר תמונה") else tr("החלף תמונה"),
                        icon = FutureIcons.AddAPhoto,
                        theme = theme,
                        onClick = { actions.pickPhoto(contact) },
                    )
                    if (contact.photoUri != null) {
                        FutureDivider(theme = theme)
                        FutureSettingItem(title = tr("הסר תמונה"), icon = FutureIcons.NoPhotography, theme = theme, showChevron = false, onClick = { pendingRemovePhoto = true })
                    }
                    FutureDivider(theme = theme)
                    FutureSettingItem(
                        title = if (contact.isBlocked) tr("בטל חסימה") else tr("חסום"),
                        summary = if (contact.isBlocked) "שיחות ממנו נדחות" else null,
                        icon = FutureIcons.Block,
                        theme = theme,
                        showChevron = false,
                        onClick = { actions.toggleBlocked(contact) },
                    )
                    FutureDivider(theme = theme)
                    FutureSettingItem(title = tr("מחק איש קשר"), icon = FutureIcons.Delete, theme = theme, showChevron = false, onClick = { pendingDelete = true })
                }
            }
        }
    }

    if (menuOpen) {
        FutureOptionsMenu(theme = theme, onDismissRequest = { menuOpen = false }, header = contact.name) {
            fun pick(action: () -> Unit): () -> Unit = { menuOpen = false; action() }
            ContactMenuRows(contact, theme, actions, onDelete = { pendingDelete = true }, pick = ::pick)
            FutureMenuRow(tr("ערוך פרטים"), FutureIcons.Edit, theme, pick { editing = true })
        }
    }
    if (pendingDelete) {
        ConfirmDialog(message = "למחוק את ${contact.name}?$SYNC_DELETE_NOTE", theme = theme, confirmLabel = tr("מחק"), onCancel = { pendingDelete = false }, onConfirm = {
            pendingDelete = false
            actions.delete(contact)
        })
    }
    if (pendingRemovePhoto) {
        ConfirmDialog(message = "להסיר את התמונה של ${contact.name}?", theme = theme, confirmLabel = "הסר", onCancel = { pendingRemovePhoto = false }, onConfirm = {
            pendingRemovePhoto = false
            actions.removePhoto(contact)
        })
    }
    if (editing) {
        ContactEditDetailsDialog(initial = details, theme = theme, onDismiss = { editing = false }, onSave = { updated ->
            // הדיאלוג נסגר רק אחרי שהשמירה הצליחה - כשלון משאיר את העריכה על המסך
            actions.withWrite {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { repository.updateContactDetails(contact.id, updated) }
                    if (ok) {
                        details = updated
                        editing = false
                    } else {
                        actions.notify("לא ניתן לשמור את הפרטים")
                    }
                }
            }
        })
    }
}

@Composable
private fun ContactEditDetailsDialog(initial: ContactDetails, theme: FutureTheme, onDismiss: () -> Unit, onSave: (ContactDetails) -> Unit) {
    var email by remember { mutableStateOf(initial.email) }
    var organization by remember { mutableStateOf(initial.organization) }
    var jobTitle by remember { mutableStateOf(initial.jobTitle) }
    var address by remember { mutableStateOf(initial.address) }
    var notes by remember { mutableStateOf(initial.notes) }
    FutureDialog(
        theme = theme,
        onDismissRequest = onDismiss,
        title = tr("עריכת פרטים"),
        buttons = {
            FutureButton(tr("ביטול"), theme, onDismiss, variant = FutureButtonVariant.Secondary)
            FutureButton(tr("שמור"), theme, { onSave(ContactDetails(email, organization, jobTitle, address, notes)) })
        },
    ) {
        Column(modifier = Modifier.escapeTextFieldFocusTrap()) {
            FutureFormField(tr("אימייל"), email, { email = it }, theme, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            FutureFormField(tr("ארגון"), organization, { organization = it }, theme, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            FutureFormField(tr("תפקיד"), jobTitle, { jobTitle = it }, theme, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            FutureFormField(tr("כתובת"), address, { address = it }, theme, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            FutureFormField(tr("הערות"), notes, { notes = it }, theme, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        }
    }
}

/** איש קשר חדש, בתוך האפליקציה - עורך אנשי הקשר של המערכת מושבת במכשיר. */
@Composable
fun AddContactDialog(theme: FutureTheme, initialNumber: String = "", onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    val type = rememberFutureType()
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf(initialNumber) }
    val numberOk = number.isBlank() || isValidPhone(number)
    FutureDialog(
        theme = theme,
        onDismissRequest = onDismiss,
        title = tr("איש קשר חדש"),
        buttons = {
            FutureButton(tr("ביטול"), theme, onDismiss, variant = FutureButtonVariant.Secondary)
            FutureButton(tr("שמור"), theme, { if (name.isNotBlank() && numberOk) onSave(name.trim(), number.trim()) }, enabled = name.isNotBlank() && numberOk)
        },
    ) {
        Column(modifier = Modifier.escapeTextFieldFocusTrap()) {
            FutureFormField(tr("שם"), name, { name = it }, theme, autoFocus = true, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            FutureFormField(
                tr("טלפון"),
                number,
                { number = it },
                theme,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            if (!numberOk) {
                Text("מספר טלפון לא תקין", color = theme.dangerColor, fontSize = type.summary)
            }
        }
    }
}

/**
 * מספר טלפון לתצוגה: בפורמט אחיד (מקפים גם במספר בינלאומי), ועטוף ב-LRI…PDI
 * כדי שבשורה RTL הוא יוצג משמאל לימין. בלי זה "+972..." הוצג כ-"972...+".
 */
internal fun displayNumber(number: String): String {
    val formatted = android.telephony.PhoneNumberUtils.formatNumber(number, "IL") ?: number
    return "\u2066$formatted\u2069"
}
