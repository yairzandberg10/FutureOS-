package com.future.calendar.ui

import com.future.sharednav.i18n.tr
import com.future.sharednav.systemui.StatusBarInset

import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.components.FutureSwitch
import com.future.sharednav.components.FutureOptionsMenu
import com.future.sharednav.components.FutureMenuRow
import com.future.sharednav.components.FutureDialogButtons
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.components.FutureFormField
import com.future.sharednav.theme.idleFieldColor
import com.future.sharednav.theme.mutedTextColor
import com.future.sharednav.theme.FutureMotion
import com.future.sharednav.theme.readableAccentColor
import com.future.sharednav.theme.idleChipColor
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.focus.focusMotion
import com.future.sharednav.components.FutureButton
import com.future.sharednav.theme.onReadableAccentColor
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.FutureShapes
import com.future.sharednav.focus.bringIntoViewOnFocus

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.sharednav.components.AppDialog
import com.future.calendar.data.CalendarEvent
import com.future.calendar.data.EventRepeat
import com.future.calendar.data.CalMonth
import com.future.calendar.data.CalendarKind
import com.future.calendar.data.CalendarMonths
import com.future.sharednav.components.FutureCard
import com.future.sharednav.components.FutureDivider
import com.future.sharednav.components.FutureSectionHeader
import com.future.sharednav.components.FutureSettingItem
import com.future.calendar.data.DafYomi
import com.future.calendar.data.DayZmanim
import com.future.calendar.data.HebrewDateFormatter
import com.future.calendar.data.HebrewNumerals
import com.future.sharednav.focus.escapeTextFieldFocusTrap
import com.future.sharednav.theme.FutureTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import com.future.sharednav.focus.animateFocusColor
import com.future.sharednav.focus.focusScale
import androidx.compose.ui.zIndex

enum class CalendarViewMode { DAY, WEEK, MONTH, YEAR }

private val HEBREW_WEEKDAY_LABELS = listOf(tr("א"), tr("ב"), tr("ג"), tr("ד"), tr("ה"), tr("ו"), tr("ש"))
private val HE_LOCALE = Locale.forLanguageTag("he")

private fun LocalDate.sundayStartColumn(): Int = dayOfWeek.value % 7
private fun LocalDate.weekStart(): LocalDate = this.minusDays(sundayStartColumn().toLong())

@Composable
fun CalendarHomeScreen(
    viewMode: CalendarViewMode,
    month: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    theme: FutureTheme,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onChangeViewMode: (CalendarViewMode) -> Unit,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenMonth: (CalMonth) -> Unit,
    onAddEvent: () -> Unit,
    onEditEvent: (CalendarEvent) -> Unit,
    onDeleteEvent: (CalendarEvent) -> Unit,
    onGoToday: () -> Unit,
    onOpenSettings: () -> Unit,
    resolvedLat: Double,
    resolvedLon: Double,
    showWeather: Boolean,
    kind: CalendarKind = CalendarKind.COMBINED,
    usingFallbackLocation: Boolean = false,
    // false כשדיאלוג (עורך אירוע, אישור מחיקה) פתוח - Options לא פותח תפריט מאחוריו
    optionsEnabled: Boolean = true,
    // true אחרי חזרה מההגדרות: הפוקוס חוזר לכפתור ההגדרות שממנו נפתחו
    focusSettingsOnEnter: Boolean = false,
) {
    // תפריט Options כללי (אירוע חדש, היום, הגדרות). קודם Options לא עשה כלום
    // בתצוגת חודש, שבוע ושנה, וגם ביום כשאין אירוע ממוקד.
    var generalMenu by remember { mutableStateOf(false) }
    com.future.sharednav.nav.onOptionsKeyPress { if (optionsEnabled && viewMode != CalendarViewMode.DAY) generalMenu = true }
    val settingsButtonFocus = remember { FocusRequester() }
    if (generalMenu) {
        FutureOptionsMenu(theme = theme, onDismissRequest = { generalMenu = false }, header = "לוח שנה") {
            FutureMenuRow(tr("אירוע חדש"), FutureIcons.Add, theme, { generalMenu = false; onAddEvent() })
            FutureMenuRow("היום", FutureIcons.CalendarToday, theme, { generalMenu = false; onGoToday() })
            FutureMenuRow("הגדרות", FutureIcons.Settings, theme, { generalMenu = false; onOpenSettings() })
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    // TITLE_GAP_DP: בלי הריווח חצי העליון של הכפתורים ישב מתחת לשורת המצב.
                    modifier = Modifier.fillMaxWidth().padding(top = StatusBarInset.TITLE_GAP_DP.dp).padding(20.dp, 20.dp, 20.dp, 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FocusableIconButton(icon = FutureIcons.Settings, theme = theme, onClick = onOpenSettings, focusRequester = settingsButtonFocus, description = "הגדרות")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FocusableIconButton(icon = FutureIcons.CalendarToday, theme = theme, onClick = onGoToday, description = "היום")
                        FocusableIconButton(icon = FutureIcons.Add, theme = theme, onClick = onAddEvent, description = tr("אירוע חדש"))
                    }
                }

                if (usingFallbackLocation) {
                    Text(
                        tr("אין מיקום GPS זמין - הזמנים מוצגים לפי עיר ברירת המחדל"),
                        color = theme.textColor.copy(alpha = 0.55f),
                        fontSize = FutureTypography.caption,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)
                    )
                }

                val modes = listOf(CalendarViewMode.DAY, CalendarViewMode.WEEK, CalendarViewMode.MONTH, CalendarViewMode.YEAR)
                com.future.sharednav.components.FutureTabRow(
                    items = listOf(tr("יום"), tr("שבוע"), tr("חודש"), tr("שנה")),
                    selectedIndex = modes.indexOf(viewMode),
                    theme = theme,
                    onSelect = { onChangeViewMode(modes[it]) },
                )

                if (!hasPermission) {
                    PermissionRequiredMessage(theme = theme, onRequestPermission = onRequestPermission)
                    return@Column
                }

                when (viewMode) {
                    CalendarViewMode.MONTH -> {
                        // בלוח עברי החודש נגזר מהתאריך הנבחר (חודש עברי שלם), אחרת מהחודש הלועזי.
                        val calMonth = remember(kind, if (kind == CalendarKind.HEBREW) selectedDate else month) {
                            if (kind == CalendarKind.HEBREW) CalendarMonths.hebrewContaining(selectedDate)
                            else CalendarMonths.gregorian(month, kind)
                        }
                        MonthNavigationRow(month = calMonth, theme = theme, onPrevMonth = onPrevMonth, onNextMonth = onNextMonth)
                        WeekDayHeaderRow(theme = theme)
                        MonthGrid(
                            month = calMonth,
                            selectedDate = selectedDate,
                            today = today,
                            eventsByDate = eventsByDate,
                            theme = theme,
                            kind = kind,
                            onMoveTo = onSelectDate,
                            onOpenDay = onOpenDay
                        )
                    }
                    CalendarViewMode.WEEK -> WeekView(
                        selectedDate = selectedDate,
                        today = today,
                        eventsByDate = eventsByDate,
                        theme = theme,
                        kind = kind,
                        onPrevWeek = onPrevWeek,
                        onNextWeek = onNextWeek,
                        onOpenDay = onOpenDay
                    )
                    CalendarViewMode.DAY -> DayView(
                        date = selectedDate,
                        events = eventsByDate[selectedDate] ?: emptyList(),
                        theme = theme,
                        onPrevDay = onPrevDay,
                        onNextDay = onNextDay,
                        onAddEvent = onAddEvent,
                        onEditEvent = onEditEvent,
                        onDeleteEvent = onDeleteEvent,
                        lat = resolvedLat,
                        lon = resolvedLon,
                        showWeather = showWeather,
                        kind = kind,
                        onGeneralMenu = { generalMenu = true },
                        optionsEnabled = optionsEnabled,
                    )
                    CalendarViewMode.YEAR -> YearView(
                        title = if (kind == CalendarKind.HEBREW) CalendarMonths.hebrewYearLabel(selectedDate)
                        else if (kind == CalendarKind.COMBINED) "${month.year} · ${CalendarMonths.hebrewYearLabel(month.atDay(1))}"
                        else month.year.toString(),
                        months = if (kind == CalendarKind.HEBREW) CalendarMonths.hebrewYear(selectedDate)
                        else (1..12).map { CalendarMonths.gregorian(YearMonth.of(month.year, it), kind) },
                        selectedDate = selectedDate,
                        today = today,
                        eventsByDate = eventsByDate,
                        theme = theme,
                        kind = kind,
                        onPrevYear = onPrevYear,
                        onNextYear = onNextYear,
                        onOpenMonth = onOpenMonth
                    )
                }
            }
        }
    }
    // מוצהר אחרון כדי לרוץ אחרי בקשות הפוקוס ההתחלתיות של התצוגות שבפנים
    LaunchedEffect(Unit) { if (focusSettingsOnEnter) runCatching { settingsButtonFocus.requestFocus() } }
}

@Composable
private fun PermissionRequiredMessage(theme: FutureTheme, onRequestPermission: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(tr("כדי להציג את לוח השנה צריך לאשר הרשאה"), color = theme.textColor.copy(alpha = 0.7f), fontSize = FutureTypography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(16.dp))
        FutureButton(tr("אשר הרשאה"), theme, onRequestPermission)
    }
}

@Composable
private fun MonthNavigationRow(month: CalMonth, theme: FutureTheme, onPrevMonth: () -> Unit, onNextMonth: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FocusableIconButton(icon = FutureIcons.ChevronRight, theme = theme, onClick = onPrevMonth, description = "חודש קודם")
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(month.title, textAlign = TextAlign.Center, fontSize = FutureTypography.title, fontWeight = FontWeight.SemiBold, color = theme.textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (month.subtitle.isNotBlank()) {
                Text(month.subtitle, textAlign = TextAlign.Center, fontSize = FutureTypography.caption, color = theme.mutedTextColor, maxLines = 1)
            }
        }
        FocusableIconButton(icon = FutureIcons.ChevronLeft, theme = theme, onClick = onNextMonth, description = "חודש הבא")
    }
}

@Composable
private fun WeekDayHeaderRow(theme: FutureTheme) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)) {
        HEBREW_WEEKDAY_LABELS.forEach { label ->
            Text(label, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = FutureTypography.label, color = theme.mutedTextColor)
        }
    }
}

/**
 * רשת החודש. הפוקוס הוא התאריך הנבחר עצמו ([selectedDate]) ולא אינדקס
 * פנימי: כל תזוזה מחשבת תאריך חדש ומעבירה אותו ל-[onMoveTo], שמעדכן גם את
 * החודש כשהתאריך יוצא ממנו. כך מעבר חודש בחצים ממשיך בדיוק מהיום הסמוך
 * (ולא קופץ ליום הראשון), והפוקוס לא "נגנב" מכפתורי הניווט בכל החלפת חודש.
 *
 * RTL: העמודה הראשונה (ראשון) מימין, ולכן ימינה = יום קודם, שמאלה = יום הבא.
 * למעלה מהשורה הראשונה יוצא מהרשת אל הכפתורים שמעליה.
 */
@Composable
private fun MonthGrid(
    month: CalMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    theme: FutureTheme,
    kind: CalendarKind,
    onMoveTo: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit
) {
    val leadingBlanks = month.first.sundayStartColumn()
    val totalCells = (((leadingBlanks + month.length + 6) / 7) * 7).coerceAtLeast(35)
    val cells: List<LocalDate?> = (0 until totalCells).map { i ->
        val offset = i - leadingBlanks
        if (offset in 0 until month.length) month.first.plusDays(offset.toLong()) else null
    }
    // תאריך נבחר מחוץ לחודש המוצג (אחרי מעבר חודש בכפתורים) - הפוקוס על היום הראשון.
    val focusDate = if (selectedDate in month) selectedDate else month.first
    val focusedIndex = cells.indexOf(focusDate)

    var isGridFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .focusRequester(focusRequester)
            .onFocusChanged { isGridFocused = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionRight -> { onMoveTo(focusDate.minusDays(1)); true }
                    Key.DirectionLeft -> { onMoveTo(focusDate.plusDays(1)); true }
                    Key.DirectionDown -> { onMoveTo(focusDate.plusDays(7)); true }
                    Key.DirectionUp -> {
                        // שבוע אחורה רק אם הוא עדיין בחודש המוצג. focusedIndex >= 7 כלל גם
                        // את המשבצות הריקות שלפני ה-1, ולכן ↑ מהשורה העליונה קפץ לחודש הקודם
                        // במקום לעלות לכפתורים. בלוח עברי אין YearMonth - בודקים לפי התאריכים.
                        val target = focusDate.minusDays(7)
                        if (target in cells) { onMoveTo(target); true } else false
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onOpenDay(focusDate); true }
                    else -> false
                }
            }
    ) {
        cells.chunked(7).forEachIndexed { rowIndex, rowCells ->
            Row(modifier = Modifier.fillMaxWidth()) {
                rowCells.forEachIndexed { colIndex, date ->
                    val cellIndex = rowIndex * 7 + colIndex
                    Box(modifier = Modifier.weight(1f).aspectRatio(1f).padding(2.dp)) {
                        if (date != null) {
                            DayCell(
                                date = date,
                                isToday = date == today,
                                isSelected = date == selectedDate,
                                isFocused = isGridFocused && cellIndex == focusedIndex,
                                hasEvents = eventsByDate[date]?.isNotEmpty() == true,
                                theme = theme,
                                kind = kind
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * תא יום. עברי - היום באותיות; לועזי - במספר; משולב - המספר הלועזי גדול
 * ומתחתיו היום העברי באותיות קטנות, כך ששני התאריכים נקראים בבת אחת.
 * הפוקוס הוא מילוי 14% ומסגרת בהדגשה, כמו בכל פריט ממוקד ברשת.
 */
@Composable
private fun DayCell(date: LocalDate, isToday: Boolean, isSelected: Boolean, isFocused: Boolean, hasEvents: Boolean, theme: FutureTheme, kind: CalendarKind) {
    val shape = FutureShapes.sm
    val accent = theme.readableAccentColor
    // נזכר לפי התאריך - לא מחושב מחדש (ICU) בכל תזוזת פוקוס ברשת.
    val primary = remember(date, kind) { if (kind == CalendarKind.HEBREW) CalendarMonths.hebrewDayLabel(date) else date.dayOfMonth.toString() }
    val secondary = remember(date, kind) { if (kind == CalendarKind.COMBINED) CalendarMonths.hebrewDayLabel(date) else null }
    val bgColor by animateColorAsState(
        when {
            isFocused -> accent.copy(alpha = 0.14f)
            isSelected -> theme.textColor.copy(alpha = 0.08f)
            else -> Color.Transparent
        },
        FutureMotion.focusColorSpec,
        label = "dayBg"
    )
    val ring by animateColorAsState(if (isFocused) accent else Color.Transparent, FutureMotion.focusColorSpec, label = "dayRing")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isFocused) 1f else 0f)
            .focusScale(isFocused, focusedScale = 1.1f)
            .clip(shape)
            .background(bgColor)
            .border(width = FutureDimens.focusBorderItem, color = ring, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(if (secondary != null) 22.dp else 26.dp)
                    .clip(CircleShape)
                    .then(if (isToday) Modifier.background(accent) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    primary,
                    fontSize = if (kind == CalendarKind.HEBREW) FutureTypography.label else FutureTypography.body,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday) theme.onReadableAccentColor else theme.textColor,
                    maxLines = 1
                )
            }
            if (secondary != null) {
                Text(secondary, fontSize = FutureTypography.caption, color = theme.mutedTextColor, maxLines = 1)
            }
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(width = 12.dp, height = 3.dp)
                    .clip(FutureShapes.xs)
                    .background(if (hasEvents) accent else Color.Transparent)
            )
        }
    }
}

@Composable
private fun WeekView(
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    theme: FutureTheme,
    kind: CalendarKind,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onOpenDay: (LocalDate) -> Unit
) {
    val start = selectedDate.weekStart()
    val days = (0..6).map { start.plusDays(it.toLong()) }
    // בלי פוקוס התחלתי מפורש, המעבר לתצוגת שבוע (למשל מהגדרות או מתצוגת חודש)
    // משאיר את המסך בלי שום פריט מודגש ב-D-pad - בדיוק כמו ב-MonthGrid.
    // הפוקוס על היום הנבחר (אם הוא בשבוע המוצג), אחרת על היום הראשון.
    val firstRowFocusRequester = remember(start) { FocusRequester() }
    val focusDate = if (selectedDate in days) selectedDate else days.first()
    LaunchedEffect(start) { runCatching { firstRowFocusRequester.requestFocus() } }

    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FocusableIconButton(icon = FutureIcons.ChevronRight, theme = theme, onClick = onPrevWeek, description = "שבוע קודם")
        Text(
            "${start.dayOfMonth} ${start.month.getDisplayName(JavaTextStyle.SHORT, HE_LOCALE)} – ${days.last().dayOfMonth} ${days.last().month.getDisplayName(JavaTextStyle.SHORT, HE_LOCALE)}",
            modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = FutureTypography.bodyLarge, fontWeight = FontWeight.SemiBold, color = theme.textColor
        )
        FocusableIconButton(icon = FutureIcons.ChevronLeft, theme = theme, onClick = onNextWeek, description = "שבוע הבא")
    }

    LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(days, key = { it.toEpochDay() }) { date ->
            WeekDayRow(
                date = date,
                isToday = date == today,
                events = eventsByDate[date] ?: emptyList(),
                theme = theme,
                onClick = { onOpenDay(date) },
                focusRequester = if (date == focusDate) firstRowFocusRequester else null,
                kind = kind
            )
        }
    }
}

@Composable
private fun WeekDayRow(date: LocalDate, isToday: Boolean, events: List<CalendarEvent>, theme: FutureTheme, onClick: () -> Unit, focusRequester: FocusRequester? = null, kind: CalendarKind = CalendarKind.COMBINED) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = FutureShapes.row
    val bgColor by animateColorAsState(if (isFocused) theme.readableAccentColor.copy(alpha = 0.14f) else theme.idleChipColor, FutureMotion.focusColorSpec, label = "weekRowBg")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusMotion(interactionSource)
            .clip(shape)
            .background(bgColor)
            .then(if (isFocused) Modifier.border(width = FutureDimens.focusBorderItem, color = theme.readableAccentColor, shape = shape) else Modifier)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .focusable(interactionSource = interactionSource).bringIntoViewOnFocus()
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).then(if (isToday) Modifier.background(theme.readableAccentColor) else Modifier.background(theme.textColor.copy(alpha = 0.08f))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (kind == CalendarKind.HEBREW) CalendarMonths.hebrewDayLabel(date) else date.dayOfMonth.toString(),
                fontSize = FutureTypography.body, fontWeight = FontWeight.Bold, color = if (isToday) theme.onReadableAccentColor else theme.textColor
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            val weekday = date.dayOfWeek.getDisplayName(JavaTextStyle.FULL, HE_LOCALE)
            val dayTitle = when (kind) {
                CalendarKind.COMBINED -> "$weekday · ${CalendarMonths.hebrewDayLabel(date)} ${CalendarMonths.hebrewMonthName(date)}"
                CalendarKind.HEBREW -> "$weekday · ${CalendarMonths.hebrewDayLabel(date)} ${CalendarMonths.hebrewMonthName(date)}"
                CalendarKind.GREGORIAN -> weekday
            }
            Text(dayTitle, fontSize = FutureTypography.summary, fontWeight = FontWeight.SemiBold, color = theme.textColor, maxLines = 1)
            if (events.isEmpty()) {
                Text(tr("אין אירועים"), fontSize = FutureTypography.caption, color = theme.textColor.copy(alpha = 0.4f))
            } else {
                val shown = events.take(2)
                shown.forEach { Text("• \u2068${it.title}\u2069", fontSize = FutureTypography.caption, color = theme.textColor.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (events.size > shown.size) {
                    Text("+${events.size - shown.size} נוספים", fontSize = FutureTypography.caption, color = theme.textColor.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun DayView(
    date: LocalDate,
    events: List<CalendarEvent>,
    theme: FutureTheme,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onAddEvent: () -> Unit,
    onEditEvent: (CalendarEvent) -> Unit,
    onDeleteEvent: (CalendarEvent) -> Unit,
    lat: Double,
    lon: Double,
    showWeather: Boolean,
    kind: CalendarKind = CalendarKind.COMBINED,
    onGeneralMenu: () -> Unit = {},
    optionsEnabled: Boolean = true,
) {
    var menuFor by remember { mutableStateOf<CalendarEvent?>(null) }
    // עוקב אחרי האירוע הממוקד כרגע ברשימת היום, כדי שמקש Options יוכל לפתוח
    // את תפריט העריכה/מחיקה שלו - בלי זה התפריט לא נגיש בכלל במכשיר אמיתי,
    // כי מקש Options הפיזי נחסם ברמת המערכת ולעולם לא מגיע כ-Key.Menu לאפליקציה.
    var focusedEvent by remember { mutableStateOf<CalendarEvent?>(null) }
    // יום אחר או רשימה שהתחלפה: הפריט הממוקד הקודם כבר לא מוצג, ולכן התפריט לא נפתח עליו
    LaunchedEffect(date) { focusedEvent = null }
    LaunchedEffect(events) { if (focusedEvent != null && focusedEvent !in events) focusedEvent = null }
    com.future.sharednav.nav.onOptionsKeyPress { if (optionsEnabled) { if (focusedEvent != null) menuFor = focusedEvent else onGeneralMenu() } }
    menuFor?.let { event ->
        EventOptionsMenu(
            event = event, theme = theme,
            onDismiss = { menuFor = null },
            onEdit = { onEditEvent(event); menuFor = null },
            onDelete = { onDeleteEvent(event); menuFor = null }
        )
    }

    val zmanim = remember(date, lat, lon) { com.future.calendar.data.ZmanimCalculator.calculate(date, lat, lon) }
    val hebrewDate = remember(date) { HebrewDateFormatter.format(date) }
    // הדף היומי מתחלף בצאת הכוכבים ולא בחצות - רק כשמציגים את היום האמיתי
    // הנוכחי (לא יום עבר/עתיד שהמשתמש דפדף אליו) יש טעם להשוות לשעון בפועל.
    val isViewingToday = date == java.time.LocalDate.now()
    val nightfallPassed = isViewingToday && zmanim.sunset?.let {
        java.time.LocalTime.now().isAfter(it.plusMinutes(40))
    } == true
    val dafYomi = remember(date, nightfallPassed) { DafYomi.forDate(date, afterNightfall = nightfallPassed) }

    var forecast by remember(lat, lon) { mutableStateOf<Map<LocalDate, com.future.calendar.data.DailyWeather>?>(null) }
    LaunchedEffect(lat, lon, showWeather) {
        if (showWeather) {
            forecast = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.future.calendar.data.WeatherService.fetchForecast(lat, lon)
            }
        }
    }
    val todayWeather = forecast?.get(date)

    // בלי פוקוס התחלתי מפורש, המסך הזה נשאר בלי שום פריט מודגש ב-D-pad עד
    // שהמשתמש לוחץ כיוון כלשהו - בדיוק כמו ב-MonthGrid.
    // יש אירועים - הפוקוס על הראשון (לא על חץ היום, ש-OK עליו מזיז יום בטעות); אין - על חץ היום הקודם.
    val prevDayFocusRequester = remember { FocusRequester() }
    val firstEventFocus = remember { FocusRequester() }
    fun focusListStart() {
        runCatching {
            if (events.isNotEmpty()) firstEventFocus.requestFocus() else prevDayFocusRequester.requestFocus()
        }.onFailure { runCatching { prevDayFocusRequester.requestFocus() } }
    }
    LaunchedEffect(Unit) { focusListStart() }
    // אחרי מחיקת אירוע (אותו יום, פחות אירועים) הפוקוס חוזר לרשימה ולא נופל על כפתור +
    var lastDayState by remember { mutableStateOf(date to events.size) }
    LaunchedEffect(date, events.size) {
        val (lastDate, lastCount) = lastDayState
        lastDayState = date to events.size
        if (lastDate == date && events.size < lastCount) focusListStart()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            FocusableIconButton(icon = FutureIcons.ChevronRight, theme = theme, onClick = onPrevDay, focusRequester = prevDayFocusRequester, description = "יום קודם")
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.dayOfWeek.getDisplayName(JavaTextStyle.FULL, HE_LOCALE), fontSize = FutureTypography.label, color = theme.mutedTextColor)
                val gregorianDate = tr("{0} ב{1}", date.dayOfMonth, date.month.getDisplayName(JavaTextStyle.FULL, HE_LOCALE))
                // בלוח עברי התאריך העברי הוא הראשי; בלועזי בלבד - אין תאריך עברי.
                val primary = if (kind == CalendarKind.HEBREW && hebrewDate.isNotBlank()) hebrewDate else gregorianDate
                val secondary = when (kind) {
                    CalendarKind.HEBREW -> gregorianDate
                    CalendarKind.COMBINED -> hebrewDate
                    CalendarKind.GREGORIAN -> ""
                }
                Text(primary, fontSize = FutureTypography.bodyLarge, fontWeight = FontWeight.Bold, color = theme.textColor, maxLines = 1)
                if (secondary.isNotBlank()) Text(secondary, fontSize = FutureTypography.caption, color = theme.readableAccentColor, maxLines = 1)
            }
            FocusableIconButton(icon = FutureIcons.ChevronLeft, theme = theme, onClick = onNextDay, description = "יום הבא")
        }

        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showWeather && todayWeather != null) {
                item { WeatherPanel(weather = todayWeather, theme = theme) }
            }
            item { ZmanimPanel(zmanim = zmanim, theme = theme) }
            if (dafYomi != null) {
                item { DafYomiPanel(masechet = dafYomi.masechet, daf = dafYomi.daf, theme = theme) }
            }
            if (events.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        Text(tr("אין אירועים ביום זה"), color = theme.mutedTextColor, fontSize = FutureTypography.body)
                    }
                }
            } else {
                items(events, key = { "${it.id}-${it.startMillis}" }) { event ->
                    EventRow(
                        event = event, date = date, theme = theme, onClick = { onEditEvent(event) }, onMenu = { menuFor = event },
                        onFocusChanged = { isFocused -> if (isFocused) focusedEvent = event },
                        focusRequester = if (event === events.first()) firstEventFocus else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun ZmanimPanel(zmanim: DayZmanim, theme: FutureTheme) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(FutureShapes.lg).background(theme.textColor.copy(alpha = 0.06f)).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(FutureIcons.WbTwilight, contentDescription = null, tint = theme.accentColor, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(tr("זמני היום"), fontSize = FutureTypography.label, fontWeight = FontWeight.SemiBold, color = theme.textColor.copy(alpha = 0.7f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        val rows = buildList {
            zmanim.sunrise?.let { add("נץ החמה" to it) }
            zmanim.chatzot?.let { add("חצות היום" to it) }
            zmanim.sofZmanShema?.let { add("סוף זמן ק״ש" to it) }
            zmanim.sunset?.let { add("שקיעה" to it) }
            zmanim.candleLighting?.let { add("הדלקת נרות" to it) }
            zmanim.motzeiShabbat?.let { add("צאת שבת" to it) }
        }
        rows.chunked(2).forEach { rowPair ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                rowPair.forEach { (label, time) ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(label, fontSize = FutureTypography.caption, color = theme.mutedTextColor)
                        Text("%02d:%02d".format(time.hour, time.minute), fontSize = FutureTypography.body, fontWeight = FontWeight.SemiBold, color = theme.textColor)
                    }
                }
                if (rowPair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DafYomiPanel(masechet: String, daf: Int, theme: FutureTheme) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(FutureShapes.lg).background(theme.accentColor.copy(alpha = 0.12f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(FutureIcons.MenuBook, contentDescription = null, tint = theme.accentColor, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(tr("דף יומי"), fontSize = FutureTypography.caption, color = theme.mutedTextColor)
            Text("$masechet דף ${com.future.calendar.data.HebrewNumerals.toHebrew(daf)}", fontSize = FutureTypography.body, fontWeight = FontWeight.Bold, color = theme.textColor)
        }
    }
}

@Composable
private fun WeatherPanel(weather: com.future.calendar.data.DailyWeather, theme: FutureTheme) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(FutureShapes.lg).background(theme.textColor.copy(alpha = 0.06f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(weather.icon, contentDescription = weather.description, tint = theme.textColor, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(weather.description, fontSize = FutureTypography.label, color = theme.textColor.copy(alpha = 0.6f))
            val tempLabel = if (weather.currentTemp != null) {
                tr("{0}° (מקסימום {1}° · מינימום {2}°)", weather.currentTemp.toInt(), weather.maxTemp.toInt(), weather.minTemp.toInt())
            } else {
                tr("מקסימום {0}° · מינימום {1}°", weather.maxTemp.toInt(), weather.minTemp.toInt())
            }
            Text(tempLabel, fontSize = FutureTypography.body, fontWeight = FontWeight.SemiBold, color = theme.textColor)
        }
    }
}

/**
 * תצוגת השנה: ארבעה חודשים בשורה בתאים בגובה קבוע, כך ש-12 חודשים (או 13
 * בשנה עברית מעוברת) נכנסים במסך אחד בלי גלילה ובלי שורות בגבהים שונים.
 * קודם היו 3 בשורה, והמשפט "N ימים עם אירועים" נשבר לשתי שורות בתאים הצרים.
 */
@Composable
private fun YearView(
    title: String,
    months: List<CalMonth>,
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<CalendarEvent>>,
    theme: FutureTheme,
    kind: CalendarKind,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
    onOpenMonth: (CalMonth) -> Unit
) {
    val columns = 4
    // לכל חודש: מספר הימים עם אירועים ושמות התווית - מחושבים פעם אחת ולא בכל תזוזת פוקוס.
    val eventDayCounts = remember(months, eventsByDate) {
        months.map { month -> eventsByDate.count { (date, list) -> list.isNotEmpty() && date in month } }
    }
    val monthNames = remember(months, kind) {
        months.map { month ->
            (if (kind == CalendarKind.HEBREW) CalendarMonths.hebrewMonthName(month.first)
            else month.first.month.getDisplayName(JavaTextStyle.SHORT, HE_LOCALE)) to
                (if (kind == CalendarKind.COMBINED) CalendarMonths.hebrewMonthName(month.first) else null)
        }
    }
    val initial = months.indexOfFirst { selectedDate in it }.coerceAtLeast(0)
    var focusedIndex by remember(months.firstOrNull()?.first) { mutableIntStateOf(initial) }
    var isGridFocused by remember { mutableStateOf(false) }
    val gridFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { gridFocusRequester.requestFocus() } }

    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FocusableIconButton(icon = FutureIcons.ChevronRight, theme = theme, onClick = onPrevYear, description = "שנה קודמת")
        Text(title, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = FutureTypography.title, fontWeight = FontWeight.SemiBold, color = theme.textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FocusableIconButton(icon = FutureIcons.ChevronLeft, theme = theme, onClick = onNextYear, description = "שנה הבאה")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .focusRequester(gridFocusRequester)
            .onFocusChanged { isGridFocused = it.isFocused }
            .focusable()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val current = focusedIndex.coerceIn(0, months.lastIndex)
                fun go(n: Int): Boolean = if (n in months.indices) { focusedIndex = n; true } else false
                when (event.key) {
                    // RTL: החודש הראשון מימין.
                    Key.DirectionRight -> go(current - 1) || true
                    Key.DirectionLeft -> go(current + 1) || true
                    Key.DirectionDown -> go(current + columns) || true
                    // מהשורה העליונה - החוצה אל כפתורי השנה.
                    Key.DirectionUp -> go(current - columns)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { onOpenMonth(months[current]); true }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        months.chunked(columns).forEachIndexed { rowIndex, rowMonths ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowMonths.forEachIndexed { colIndex, month ->
                    val idx = rowIndex * columns + colIndex
                    val eventDays = eventDayCounts[idx]
                    MonthMiniCard(
                        name = monthNames[idx].first,
                        // במשולב - גם החודש העברי שבו החודש הלועזי מתחיל.
                        secondary = monthNames[idx].second,
                        isCurrent = today in month,
                        eventDays = eventDays,
                        isFocused = isGridFocused && idx == focusedIndex,
                        theme = theme,
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(columns - rowMonths.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MonthMiniCard(name: String, secondary: String?, isCurrent: Boolean, eventDays: Int, isFocused: Boolean, theme: FutureTheme, modifier: Modifier) {
    val shape = FutureShapes.sm
    val accent = theme.readableAccentColor
    val bg by animateColorAsState(if (isFocused) accent.copy(alpha = 0.14f) else theme.idleChipColor, FutureMotion.focusColorSpec, label = "monthBg")
    val ring by animateColorAsState(if (isFocused) accent else Color.Transparent, FutureMotion.focusColorSpec, label = "monthRing")
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(shape)
            .background(bg)
            .border(width = FutureDimens.focusBorderControl, color = ring, shape = shape)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            name,
            fontSize = FutureTypography.summary,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isCurrent) accent else theme.textColor,
            maxLines = 1
        )
        if (secondary != null) {
            Text(secondary, fontSize = FutureTypography.caption, color = theme.mutedTextColor, maxLines = 1)
        }
        // נקודה + מספר הימים עם אירועים, במקום משפט שלא נכנס בתא.
        if (eventDays > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(accent))
                Spacer(modifier = Modifier.width(3.dp))
                Text("$eventDays", fontSize = FutureTypography.caption, color = theme.mutedTextColor)
            }
        }
    }
}

@Composable
private fun EventRow(event: CalendarEvent, date: LocalDate, theme: FutureTheme, onClick: () -> Unit, onMenu: () -> Unit, onFocusChanged: (Boolean) -> Unit = {}, focusRequester: FocusRequester? = null) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(isFocused) { onFocusChanged(isFocused) }
    val shape = FutureShapes.row
    val bgColor by animateColorAsState(if (isFocused) theme.readableAccentColor.copy(alpha = 0.14f) else theme.idleChipColor, FutureMotion.focusColorSpec, label = "eventRowBg")
    val timeLabel = if (event.allDay) tr("כל היום") else {
        val start = java.time.Instant.ofEpochMilli(event.startMillis).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        val end = java.time.Instant.ofEpochMilli(event.endMillis).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        val eventDays = event.days
        // אירוע רב-יומי: ביום הראשון רק ההתחלה, באחרון רק הסיום, באמצע כל היום - לא שעות היום הראשון בכל יום.
        // LRI…PDI: בשורה RTL הטווח הוצג הפוך ("10:00–09:00").
        when {
            eventDays.size > 1 && date == eventDays.first() -> "מ-\u2066%02d:%02d\u2069".format(start.hour, start.minute)
            eventDays.size > 1 && date == eventDays.last() -> "עד \u2066%02d:%02d\u2069".format(end.hour, end.minute)
            eventDays.size > 1 -> tr("כל היום")
            else -> "\u2066%02d:%02d–%02d:%02d\u2069".format(start.hour, start.minute, end.hour, end.minute)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusMotion(interactionSource)
            .clip(shape)
            .background(bgColor)
            .then(if (isFocused) Modifier.border(width = FutureDimens.focusBorderItem, color = theme.readableAccentColor, shape = shape) else Modifier)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .focusable(interactionSource = interactionSource).bringIntoViewOnFocus()
            .onKeyEvent { event2 ->
                if (isFocused && event2.type == KeyEventType.KeyUp && (event2.key == Key.Menu || event2.key == Key.Settings)) {
                    onMenu(); true
                } else false
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val stripeColor = if (event.color != 0) Color(event.color) else theme.accentColor
        Box(modifier = Modifier.width(4.dp).height(36.dp).clip(FutureShapes.xs).background(stripeColor))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("\u2068${event.title}\u2069", color = theme.textColor, fontWeight = FontWeight.SemiBold, fontSize = FutureTypography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(timeLabel, color = theme.mutedTextColor, fontSize = FutureTypography.label)
            if (event.location.isNotBlank()) {
                Text("\u2068${event.location}\u2069", color = theme.textColor.copy(alpha = 0.4f), fontSize = FutureTypography.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun EventOptionsMenu(event: CalendarEvent, theme: FutureTheme, onDismiss: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    FutureOptionsMenu(theme = theme, onDismissRequest = onDismiss, header = event.title) {
        FutureMenuRow(tr("ערוך אירוע"), FutureIcons.Edit, theme, onEdit)
        FutureMenuRow(tr("מחק אירוע"), FutureIcons.Delete, theme, onDelete, destructive = true)
    }
}



@Composable
fun EventEditDialog(
    initialDate: LocalDate,
    editingEvent: CalendarEvent?,
    theme: FutureTheme,
    onDismiss: () -> Unit,
    onSave: (title: String, description: String, location: String, startHour: Int, startMinute: Int, endHour: Int, endMinute: Int, allDay: Boolean, repeat: EventRepeat) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val draftContext = LocalContext.current
    val draftPrefs = remember { draftContext.getSharedPreferences(DRAFT_PREFS, android.content.Context.MODE_PRIVATE) }
    // שחזור טיוטה (אם נשארה מגרסה קודמת) רק לאירוע חדש באותו יום. כיום BACK/ביטול מנקים אותה.
    val restoring = editingEvent == null && draftPrefs.getLong(DRAFT_DATE, -1L) == initialDate.toEpochDay()
    fun draftText(key: String) = if (restoring) draftPrefs.getString(key, "") ?: "" else ""

    var title by remember { mutableStateOf(editingEvent?.title ?: draftText(DRAFT_TITLE)) }
    var description by remember { mutableStateOf(editingEvent?.description ?: draftText(DRAFT_DESCRIPTION)) }
    var location by remember { mutableStateOf(editingEvent?.location ?: draftText(DRAFT_LOCATION)) }
    var allDay by remember { mutableStateOf(editingEvent?.allDay ?: (restoring && draftPrefs.getBoolean(DRAFT_ALL_DAY, false))) }
    var repeat by remember {
        mutableStateOf(if (restoring) EventRepeat.values().getOrNull(draftPrefs.getInt(DRAFT_REPEAT, 0)) ?: EventRepeat.NONE else EventRepeat.NONE)
    }

    // אירוע כל-היום נשמר בחצות UTC - בלי הסינון שעות ההתחלה/סיום יוצאות 03:00 בישראל
    val initialStart = editingEvent?.takeIf { !it.allDay }?.let {
        java.time.Instant.ofEpochMilli(it.startMillis).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    } ?: LocalTime.of(9, 0)
    val initialEnd = editingEvent?.takeIf { !it.allDay }?.let {
        java.time.Instant.ofEpochMilli(it.endMillis).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    } ?: LocalTime.of(10, 0)

    fun draftInt(key: String, default: Int) = if (restoring) draftPrefs.getInt(key, default) else default
    var startHour by remember { mutableIntStateOf(draftInt(DRAFT_START_HOUR, initialStart.hour)) }
    var startMinute by remember { mutableIntStateOf(draftInt(DRAFT_START_MINUTE, initialStart.minute)) }
    var endHour by remember { mutableIntStateOf(draftInt(DRAFT_END_HOUR, initialEnd.hour)) }
    var endMinute by remember { mutableIntStateOf(draftInt(DRAFT_END_MINUTE, initialEnd.minute)) }

    // יציאה מהטופס באמצע (BACK או לחיצה בחוץ) שומרת אירוע חדש כטיוטה. "ביטול" מוחק אותה.
    fun clearDraft() {
        if (editingEvent == null) draftPrefs.edit().clear().apply()
    }
    // הזזת ההתחלה מזיזה את הסיום באותו הפרש - משך האירוע נשמר ולא נוצר אירוע שחוצה חצות בשקט
    fun shiftStart(deltaMinutes: Int) {
        val s = Math.floorMod(startHour * 60 + startMinute + deltaMinutes, 1440)
        val en = Math.floorMod(endHour * 60 + endMinute + deltaMinutes, 1440)
        startHour = s / 60; startMinute = s % 60
        endHour = en / 60; endMinute = en % 60
    }

    // עריכת אירוע קיים: הפוקוס ההתחלתי על "שמור" ולא על שדה הכותרת, כדי שהמקלדת לא תיפתח
    // ותסתיר את שאר הטופס. אירוע חדש מתחיל בכותרת, כמו קודם.
    val saveFocus = remember { FocusRequester() }
    var saveFocused by remember { mutableStateOf(false) }
    if (editingEvent != null) {
        LaunchedEffect(Unit) {
            delay(150)
            runCatching { saveFocus.requestFocus() }
        }
    }

    // BACK או לחיצה בחוץ סוגרים את העורך וגם מנקים את הטיוטה - פתיחה חוזרת של + מתחילה נקייה (CAL-39)
    AppDialog(onDismissRequest = { clearDraft(); onDismiss() }) {
        CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
            Column(
                modifier = Modifier
                    .escapeTextFieldFocusTrap()
                    .clip(FutureShapes.dialog)
                    .background(theme.surfaceColor)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Text(if (editingEvent != null) tr("עריכת אירוע") else tr("אירוע חדש"), color = theme.textColor, fontWeight = FontWeight.Bold, fontSize = FutureTypography.dialog)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    tr("{0} ב{1}", initialDate.dayOfMonth, initialDate.month.getDisplayName(JavaTextStyle.FULL, HE_LOCALE)),
                    color = theme.mutedTextColor,
                    fontSize = FutureTypography.label
                )
                Spacer(modifier = Modifier.height(12.dp))
                EditField(tr("כותרת"), title, theme) { title = it }
                EditField(tr("מיקום"), location, theme) { location = it }
                EditField(tr("הערות"), description, theme) { description = it }

                Spacer(modifier = Modifier.height(8.dp))
                // סדרה קיימת נשארת סדרה - זמני הסדרה (כל היום, שעות, חזרה) לא נערכים מכאן (ר' updateEvent).
                // בלי להסתיר אותם, השינוי נשמר בשקט בלי השפעה.
                val seriesEdit = editingEvent?.isRecurring == true
                if (!seriesEdit) {
                    AllDayToggleRow(allDay = allDay, theme = theme, onToggle = { allDay = !allDay })
                    RepeatRow(repeat = repeat, theme = theme, onCycle = { repeat = repeat.next() })
                }

                if (!allDay && !seriesEdit) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TimeStepperField(
                            label = tr("התחלה"), hour = startHour, minute = startMinute, theme = theme,
                            onHourChange = { shiftStart(it * 60) },
                            onMinuteChange = { shiftStart(it) }
                        )
                        TimeStepperField(
                            label = tr("סיום"), hour = endHour, minute = endMinute, theme = theme,
                            onHourChange = { endHour = ((endHour + it) + 24) % 24 },
                            onMinuteChange = {
                                var m = endMinute + it; var h = endHour
                                if (m >= 60) { m -= 60; h = (h + 1) % 24 }
                                if (m < 0) { m += 60; h = (h - 1 + 24) % 24 }
                                endMinute = m; endHour = h
                            }
                        )
                    }
                }

                FutureDialogButtons {
                    FutureButton(tr("ביטול"), theme, { clearDraft(); onDismiss() }, variant = FutureButtonVariant.Secondary)
                    FutureButton(
                        if (editingEvent != null) tr("שמור") else tr("צור"), theme,
                        {
                            clearDraft()
                            onSave(title, description, location, startHour, startMinute, endHour, endMinute, allDay, repeat)
                        },
                        modifier = if (editingEvent != null) Modifier.onGloballyPositioned {
                            if (!saveFocused) { saveFocused = true; runCatching { saveFocus.requestFocus() } }
                        } else Modifier,
                        focusRequester = if (editingEvent != null) saveFocus else null,
                    )
                    if (onDelete != null) {
                        FutureButton(tr("מחק"), theme, onDelete, variant = FutureButtonVariant.Destructive)
                    }
                }
            }
        }
    }
}

/** שם קובץ ההעדפות ומפתחות הטיוטה של אירוע חדש (ר' EventEditDialog). */
private const val DRAFT_PREFS = "event_draft"
private const val DRAFT_DATE = "date"
private const val DRAFT_TITLE = "title"
private const val DRAFT_DESCRIPTION = "description"
private const val DRAFT_LOCATION = "location"
private const val DRAFT_ALL_DAY = "all_day"
private const val DRAFT_REPEAT = "repeat"
private const val DRAFT_START_HOUR = "start_hour"
private const val DRAFT_START_MINUTE = "start_minute"
private const val DRAFT_END_HOUR = "end_hour"
private const val DRAFT_END_MINUTE = "end_minute"

@Composable
private fun AllDayToggleRow(allDay: Boolean, theme: FutureTheme, onToggle: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusMotion(interactionSource)
            .clip(FutureShapes.md)
            .background(animateFocusColor(isFocused, theme.textColor.copy(alpha = 0.1f), Color.Transparent).value)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onToggle)
            .focusable(interactionSource = interactionSource).bringIntoViewOnFocus()
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(tr("כל היום"), color = theme.textColor, fontSize = FutureTypography.body)
        FutureSwitch(checked = allDay, theme = theme)
    }
}

/**
 * "חזרה" - אותה שורה כמו "כל היום": כותרת, ומשמאל הערך הנוכחי. OK עובר
 * לאפשרות הבאה (לא חוזר, כל יום, כל שבוע, כל חודש, כל שנה).
 */
@Composable
private fun RepeatRow(repeat: EventRepeat, theme: FutureTheme, onCycle: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusMotion(interactionSource)
            .clip(FutureShapes.md)
            .background(animateFocusColor(isFocused, theme.textColor.copy(alpha = 0.1f), Color.Transparent).value)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onCycle)
            .focusable(interactionSource = interactionSource).bringIntoViewOnFocus()
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(tr("חזרה"), color = theme.textColor, fontSize = FutureTypography.body)
        Text(repeat.label, color = if (repeat.rrule != null) theme.readableAccentColor else theme.mutedTextColor, fontSize = FutureTypography.body)
    }
}

@Composable
private fun TimeStepperField(label: String, hour: Int, minute: Int, theme: FutureTheme, onHourChange: (Int) -> Unit, onMinuteChange: (Int) -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val shape = FutureShapes.textField
    val ring by animateColorAsState(if (isFocused) theme.readableAccentColor else Color.Transparent, FutureMotion.focusColorSpec, label = "timeFieldRing")
    Column(
        modifier = Modifier
            .clip(shape)
            .background(theme.idleFieldColor)
            .border(FutureDimens.focusBorderControl, ring, shape)
            .focusable(interactionSource = interactionSource).bringIntoViewOnFocus()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> { onMinuteChange(15); true }
                    Key.DirectionDown -> { onMinuteChange(-15); true }
                    Key.DirectionRight -> { onHourChange(-1); true }
                    Key.DirectionLeft -> { onHourChange(1); true }
                    // בלי זה השדה הזה "בולע" את כל ארבעת מקשי הכיוון לצמיתות ואין דרך
                    // במקלדת לזוז הלאה ממנו לשדה הבא/לכפתורי שמור-מחק-ביטול - מקש
                    // האישור המרכזי הוא הדרך המפורשת לצאת קדימה מעריכת השעה.
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        focusManager.moveFocus(FocusDirection.Next)
                        true
                    }
                    else -> false
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(label, color = theme.mutedTextColor, fontSize = FutureTypography.caption)
        Text("%02d:%02d".format(hour, minute), color = theme.textColor, fontSize = FutureTypography.title, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EditField(label: String, value: String, theme: FutureTheme, onValueChange: (String) -> Unit) {
    FutureFormField(label, value, onValueChange, theme, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
}



@Composable
fun FocusableIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, theme: FutureTheme, onClick: () -> Unit, focusRequester: FocusRequester? = null, description: String = "") {
    com.future.sharednav.components.TopBarIconButton(icon, description, theme.textColor, theme.accentColor, onClick, focusRequester)
}

/**
 * הגדרות לוח השנה: סוג הלוח, תצוגה, ומיקום כתת-קטגוריה (מסך משלו) - קודם
 * רשימת עשר הערים ישבה באמצע מסך ההגדרות ודחפה את שאר ההגדרות מתחת לקצה.
 * אין כפתור חזור: מקש BACK הפיזי חוזר (MainActivity).
 */
@Composable
fun CalendarSettingsScreen(
    kind: CalendarKind,
    locationSummary: String,
    showWeather: Boolean,
    theme: FutureTheme,
    onSelectKind: (CalendarKind) -> Unit,
    onOpenLocation: () -> Unit,
    onToggleShowWeather: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    com.future.sharednav.components.ScreenScaffold(
        modifier = Modifier.padding(top = StatusBarInset.TITLE_GAP_DP.dp),
        backgroundColor = theme.backgroundColor,
        title = tr("הגדרות לוח שנה"),
        textColor = theme.textColor,
        accentColor = theme.accentColor,
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            FutureSectionHeader(tr("סוג לוח"), theme)
            FutureCard(theme = theme) {
                CalendarKind.entries.forEachIndexed { index, option ->
                    if (index > 0) FutureDivider(theme = theme)
                    FutureSettingItem(
                        title = tr("לוח {0}", option.label),
                        summary = when (option) {
                            CalendarKind.HEBREW -> tr("חודשים עבריים, ימים באותיות")
                            CalendarKind.GREGORIAN -> tr("חודשים לועזיים")
                            CalendarKind.COMBINED -> "לועזי עם תאריך עברי"
                        },
                        icon = if (option == CalendarKind.HEBREW) FutureIcons.Translate else FutureIcons.CalendarToday,
                        theme = theme,
                        showChevron = false,
                        focusRequester = if (index == 0) first else null,
                        onClick = { onSelectKind(option) },
                        trailing = {
                            if (option == kind) {
                                Icon(FutureIcons.Check, contentDescription = tr("נבחר"), tint = theme.readableAccentColor, modifier = Modifier.size(FutureDimens.iconSettingRow))
                            }
                        },
                    )
                }
            }

            FutureSectionHeader(tr("כללי"), theme)
            FutureCard(theme = theme) {
                FutureSettingItem(
                    title = tr("מיקום"),
                    summary = locationSummary,
                    icon = FutureIcons.LocationOn,
                    theme = theme,
                    onClick = onOpenLocation,
                )
                FutureDivider(theme = theme)
                FutureSettingItem(
                    title = tr("תחזית מזג אוויר"),
                    summary = if (showWeather) tr("מוצגת בתצוגת היום") else tr("כבויה"),
                    icon = FutureIcons.WbTwilight,
                    theme = theme,
                    showChevron = false,
                    onClick = onToggleShowWeather,
                    trailing = { FutureSwitch(checked = showWeather, theme = theme) },
                )
            }
        }
    }
}

/** תת-קטגוריית המיקום: GPS, או עיר קבועה לזמני היום ולתחזית. */
@Composable
fun CalendarLocationScreen(
    useGps: Boolean,
    hasLocationPermission: Boolean,
    currentRegion: com.future.calendar.data.Region,
    theme: FutureTheme,
    onToggleGps: () -> Unit,
    onSelectRegion: (com.future.calendar.data.Region) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    com.future.sharednav.components.ScreenScaffold(
        modifier = Modifier.padding(top = StatusBarInset.TITLE_GAP_DP.dp),
        backgroundColor = theme.backgroundColor,
        title = tr("מיקום"),
        textColor = theme.textColor,
        accentColor = theme.accentColor,
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            FutureCard(theme = theme) {
                FutureSettingItem(
                    title = tr("מיקום GPS"),
                    summary = when {
                        useGps && !hasLocationPermission -> tr("צריך לאשר הרשאת מיקום")
                        useGps -> tr("מיקום המכשיר בפועל")
                        else -> tr("כבוי")
                    },
                    icon = FutureIcons.MyLocation,
                    theme = theme,
                    showChevron = false,
                    focusRequester = first,
                    onClick = onToggleGps,
                    trailing = { FutureSwitch(checked = useGps, theme = theme) },
                )
            }
            if (!useGps) {
                FutureSectionHeader(tr("עיר"), theme)
                FutureCard(theme = theme) {
                    com.future.calendar.data.KNOWN_REGIONS.forEachIndexed { index, region ->
                        if (index > 0) FutureDivider(theme = theme)
                        FutureSettingItem(
                            title = region.displayName,
                            theme = theme,
                            showChevron = false,
                            onClick = { onSelectRegion(region) },
                            trailing = {
                                if (region.id == currentRegion.id) {
                                    Icon(FutureIcons.Check, contentDescription = tr("נבחר"), tint = theme.readableAccentColor, modifier = Modifier.size(FutureDimens.iconSettingRow))
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
