package com.future.tasks.ui.screens

import com.future.sharednav.i18n.tr

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.CheckCircle
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.components.FutureTextField
import com.future.sharednav.components.FutureChip
import com.future.sharednav.components.FutureSectionHeader

import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.FutureShapes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.future.sharednav.components.ConfirmDialog
import com.future.sharednav.components.TopBarIconButton
import com.future.sharednav.focus.escapeTextFieldFocusTrap
import com.future.sharednav.theme.FutureTheme
import com.future.tasks.data.Task
import com.future.tasks.data.TaskPriority

@Composable
fun TaskEditorScreen(
    task: Task?,
    theme: FutureTheme,
    onSave: (title: String, notes: String, priority: Int, isDone: Boolean, reminderAt: Long?) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    // ה-remember חייב להיות ממופתח (keyed) ב-id של המשימה: כשהמסך נפתח לפני
    // שהמשימה האמיתית זמינה (task==null זמנית), ה-state מאותחל לריק - בלי
    // key זה לא היה מתאפס נכון במעבר בין משימות שונות.
    val taskKey = task?.id ?: -1
    var title by remember(taskKey) { mutableStateOf(task?.title ?: "") }
    var notes by remember(taskKey) { mutableStateOf(task?.notes ?: "") }
    var priority by remember(taskKey) { mutableStateOf(task?.priority ?: TaskPriority.NORMAL) }
    var isDone by remember(taskKey) { mutableStateOf(task?.isDone ?: false) }
    // תזכורת שכבר עברה לא נשמרת שוב - רק עתידית.
    var reminderAt by remember(taskKey) { mutableStateOf(task?.reminderAt?.takeIf { it > System.currentTimeMillis() }) }
    val reminderPresets = remember { com.future.tasks.data.TaskReminders.presets() }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun saveIfNeeded() {
        if (title.isNotBlank() || notes.isNotBlank()) {
            onSave(title.trim(), notes, priority, isDone, reminderAt)
        } else if (task == null) {
            onBack()
        } else {
            // משימה קיימת שהכותרת והתוכן שלה נמחקו - נשארים בעורך, בלי לזרוק את השינויים בשקט (F08),
            // ושואלים אם למחוק אותה. קודם BACK ו"שמור" פשוט לא עשו כלום.
            showDeleteConfirm = true
        }
    }

    // משימה חדשה מתחילה בשדה הכותרת. קודם הפוקוס ההתחלתי נפל על כפתור השמירה
    // (הראשון בשורה העליונה), וצריך היה לנווט אל השדה.
    val titleFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (task == null) runCatching { titleFocus.requestFocus() } }

    // מקש Back פיזי שומר (אלא אם המשימה ריקה לגמרי) במקום לזרוק שינויים בשקט.
    BackHandler { saveIfNeeded() }

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.escapeTextFieldFocusTrap().fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (task == null) tr("משימה חדשה") else tr("עריכת משימה"),
                        fontSize = FutureTypography.title,
                        fontWeight = FontWeight.Bold,
                        color = theme.textColor,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    TopBarIconButton(
                        if (isDone) Icons.Rounded.CheckCircle else FutureIcons.RadioButtonUnchecked,
                        tr("בוצע"),
                        theme.textColor,
                        theme.successColor,
                        { isDone = !isDone },
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    if (task != null) {
                        TopBarIconButton(FutureIcons.Delete, tr("מחק"), theme.textColor, theme.dangerColor) { showDeleteConfirm = true }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    // אותו כלל כמו BACK: משימה ריקה לא נשמרת (ר' saveIfNeeded).
                    TopBarIconButton(FutureIcons.Save, tr("שמור"), theme.textColor, theme.accentColor) {
                        saveIfNeeded()
                    }
                }

                // TK10: עם שורת התזכורת שנוספה, weight(1f) כיווץ את שדה הפרטים כמעט
                // לאפס - ↓ מהכותרת "דילג" עליו (או שהפוקוס בו לא נראה). עכשיו לשדה
                // גובה מינימלי והעורך כולו נגלל.
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    EditorField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = tr("כותרת המשימה"),
                        theme = theme,
                        singleLine = true,
                        focusRequester = titleFocus,
                    )
                    EditorField(
                        value = notes,
                        onValueChange = { notes = it },
                        placeholder = tr("פרטים נוספים"),
                        theme = theme,
                        singleLine = false,
                        modifier = Modifier.heightIn(min = 112.dp),
                    )

                    // תזכורת: צ'יפים של הדיזיין סיסטם. אין "היום 09:00" שכבר עבר - "הערב"
                    // מופיע רק לפני 20:00, אז אין שמירה שנחסמת ו-BACK תמיד יוצא (TK1).
                    Column {
                        FutureSectionHeader("תזכורת", theme, inset = false)
                        androidx.compose.foundation.lazy.LazyRow(
                            // 16dp מכל צד כדי שמסגרת הפוקוס של שבב בקצה לא תיחתך; הרוחב מורחב
                            // באותו ערך כדי שהשבב הראשון יישאר מיושר עם הכותרת (TK-NEW-03).
                            modifier = Modifier.layout { measurable, constraints ->
                                val bleed = 16.dp.roundToPx()
                                val w = constraints.maxWidth + 2 * bleed
                                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                            },
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            item {
                                FutureChip("ללא", theme, selected = reminderAt == null, onClick = { reminderAt = null })
                            }
                            val presetTimes = reminderPresets.map { it.second }
                            if (reminderAt != null && reminderAt !in presetTimes) {
                                item {
                                    FutureChip(com.future.tasks.data.TaskReminders.label(reminderAt!!), theme, selected = true, onClick = {})
                                }
                            }
                            reminderPresets.forEach { (label, at) ->
                                item {
                                    FutureChip(label, theme, selected = reminderAt == at, onClick = { reminderAt = at })
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.padding(bottom = 20.dp)) {
                        FutureSectionHeader(tr("עדיפות"), theme, inset = false)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PriorityChip(tr("נמוכה"), TaskPriority.LOW, priority, theme.textColor.copy(alpha = 0.4f), theme) { priority = it }
                            PriorityChip(tr("רגילה"), TaskPriority.NORMAL, priority, theme.warningColor, theme) { priority = it }
                            PriorityChip(tr("גבוהה"), TaskPriority.HIGH, priority, theme.dangerColor, theme) { priority = it }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            message = "למחוק את המשימה \"${task?.title.orEmpty().ifEmpty { "ללא שם" }}\"?",
            surfaceColor = theme.surfaceColor,
            textColor = theme.textColor,
            dangerColor = theme.dangerColor,
            onCancel = { showDeleteConfirm = false },
            onConfirm = { showDeleteConfirm = false; onDelete() },
        )
    }
}

@Composable
private fun EditorField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    theme: FutureTheme,
    singleLine: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: androidx.compose.ui.focus.FocusRequester? = null,
) {
    FutureTextField(
        value = value,
        onValueChange = onValueChange,
        theme = theme,
        placeholder = placeholder,
        singleLine = singleLine,
        focusRequester = focusRequester,
        modifier = modifier.fillMaxWidth(),
    )
}

/** בחירת עדיפות - הצ'יפ של הדיזיין סיסטם; הנבחר במילוי ההדגשה עם הדיו שלה (קודם
 * הצבע היה של העדיפות, אבל הטקסט נגזר מההדגשה - זוג שלא מבטיח ניגודיות). */
@Composable
private fun PriorityChip(label: String, value: Int, current: Int, @Suppress("UNUSED_PARAMETER") activeColor: Color, theme: FutureTheme, onSelect: (Int) -> Unit) {
    FutureChip(label, theme, selected = value == current, onClick = { onSelect(value) })
}
