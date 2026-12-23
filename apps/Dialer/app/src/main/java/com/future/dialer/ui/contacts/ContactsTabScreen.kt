package com.future.dialer.ui.contacts

import com.future.sharednav.i18n.tr

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import com.future.dialer.data.model.Contact
import com.future.dialer.ui.CallFormat
import com.future.dialer.ui.CallsViewModel
import com.future.dialer.ui.requestFocusWhenAttached
import com.future.sharednav.components.EmptyState
import com.future.sharednav.components.FutureAvatar
import com.future.sharednav.components.FutureListItem
import com.future.sharednav.components.ScreenTopBar
import com.future.sharednav.focus.RowListScrollContext
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.LocalFutureTheme
import com.future.sharednav.theme.favoriteColor
import java.text.Collator
import java.util.Locale

/**
 * טאב אנשי הקשר (במקום המועדפים): כל אנשי הקשר, מועדפים ראשונים ואחריהם
 * שמות בעברית ואז באותיות לועזיות. אישור פותח את כרטיס איש הקשר; ספרה
 * עוברת למקלדת (MainActivity), כמו ביומן.
 */
@Composable
fun ContactsTabScreen(
    viewModel: CallsViewModel,
    onOpen: (Contact) -> Unit,
) {
    val theme = LocalFutureTheme.current
    val contacts by viewModel.contacts.collectAsState()
    val sorted = remember(contacts) {
        val collator = Collator.getInstance(Locale.forLanguageTag("he")).apply { strength = Collator.PRIMARY }
        contacts.sortedWith(
            compareByDescending<Contact> { it.isFavorite }
                .thenBy { scriptBucket(it.name) }
                .thenComparator { a, b -> collator.compare(a.name, b.name) }
        )
    }
    // איש הקשר שנפתח אחרון: אחרי BACK הפוקוס חוזר אליו ולא לשורה הראשונה (נשמר עם מחסנית הניווט)
    var lastOpenedId by rememberSaveable { mutableStateOf<String?>(null) }
    val targetIndex = sorted.indexOfFirst { it.id == lastOpenedId }.coerceAtLeast(0)
    val listState = rememberLazyListState()
    val targetRow = remember { FocusRequester() }
    LaunchedEffect(sorted.isNotEmpty()) {
        if (sorted.isNotEmpty()) {
            // שורה רחוקה עוד לא נבנתה ברשימה העצלה - גוללים אליה לפני בקשת הפוקוס
            listState.scrollToItem(targetIndex)
            targetRow.requestFocusWhenAttached()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTopBar(title = tr("אנשי קשר"), textColor = theme.textColor, accentColor = theme.accentColor)
        if (sorted.isEmpty()) {
            EmptyState(
                icon = FutureIcons.Contacts,
                title = tr("אין אנשי קשר"),
                subtitle = tr("לחץ על מקש התפריט כדי לפתוח את אנשי הקשר"),
                textColor = theme.textColor,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            return@Column
        }
        RowListScrollContext {
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = listState,
                contentPadding = PaddingValues(start = FutureDimens.spacingMd, end = FutureDimens.spacingMd, top = FutureDimens.spacingXs, bottom = FutureDimens.spacingLg),
            ) {
                itemsIndexed(sorted, key = { _, c -> c.id }) { index, contact ->
                    FutureListItem(
                        title = contact.name,
                        summary = CallFormat.isolate(contact.phoneNumber),
                        theme = theme,
                        onClick = {
                            lastOpenedId = contact.id
                            onOpen(contact)
                        },
                        focusRequester = if (index == targetIndex) targetRow else null,
                        leading = { FutureAvatar(theme = theme, name = contact.name, photoUri = contact.photoUri) },
                        trailing = {
                            if (contact.isFavorite) {
                                Icon(FutureIcons.Star, contentDescription = tr("מועדף"), tint = theme.favoriteColor, modifier = Modifier.size(FutureDimens.iconMenuRow))
                            }
                        },
                    )
                }
            }
        }
    }
}

/** עברית קודם, אחריה אותיות לועזיות, ובסוף ספרות וסימנים. */
private fun scriptBucket(name: String): Int {
    val first = name.trim().firstOrNull() ?: return 3
    return when {
        first in '֐'..'׿' -> 0
        first.isLetter() && first.code < 0x0250 -> 1
        first.isLetter() -> 2
        else -> 3
    }
}
