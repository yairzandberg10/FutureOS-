package com.future.clock.ui

import com.future.sharednav.i18n.tr
import com.future.sharednav.components.FutureSnackbarHost
import com.future.sharednav.theme.readableAccentColor
import com.future.sharednav.components.FutureProgressBar
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.focus.bringIntoViewOnFocus
import com.future.sharednav.focus.focusScale

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.mutedTextColor
import com.future.sharednav.components.FutureButtonVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun formatElapsed(millis: Long): String = com.future.clock.logic.ClockFormat.stopwatch(millis)

/**
 * מצב שעון העצר ברמת התהליך: מעבר לשונית אחרת הורס את הקומפוזיציה של המסך,
 * ולכן המצב (ריצה, זמן, הקפות) נשמר כאן ולא ב-remember.
 */
private object StopwatchState {
    var isRunning by mutableStateOf(false)
    var elapsedBeforeStart by mutableLongStateOf(0L)
    var startedAtElapsedRealtime by mutableLongStateOf(0L)
    var displayedElapsed by mutableLongStateOf(0L)
    val laps = mutableStateListOf<Long>()
}

@Composable
private fun LapRow(lapLabel: String, time: String, theme: FutureTheme) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusScale(isFocused, focusedScale = com.future.sharednav.theme.FutureDimens.focusScale)
            .clip(com.future.sharednav.theme.FutureShapes.row)
            .background(com.future.sharednav.focus.animateFocusColor(isFocused, theme.readableAccentColor.copy(alpha = 0.14f), Color.Transparent).value)
            .bringIntoViewOnFocus()
            .focusable(interactionSource = interactionSource)
            .padding(vertical = FutureDimens.spacingSm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(lapLabel, color = theme.mutedTextColor, fontSize = FutureTypography.summary)
        Text(time, color = theme.textColor, fontSize = FutureTypography.bodyLarge, fontFamily = FutureTypography.monoFamily)
    }
}

/**
 * הזמן הרץ. קורא את displayedElapsed רק כאן, כך שהעדכון כל 30ms מרנדר מחדש
 * את הטקסט הזה בלבד ולא את כל המסך ורשימת ההקפות.
 */
@Composable
private fun ElapsedText(theme: FutureTheme) {
    Text(
        formatElapsed(StopwatchState.displayedElapsed),
        color = theme.textColor,
        fontSize = FutureTypography.hero,
        fontWeight = FutureTypography.weightLight,
        fontFamily = FutureTypography.monoFamily
    )
}

/** פס סיבוב השניות - גם הוא קורא את הזמן רק בתוכו. */
@Composable
private fun ElapsedProgress(theme: FutureTheme) {
    FutureProgressBar(
        progress = (StopwatchState.displayedElapsed % 60_000L) / 60_000f,
        theme = theme,
        modifier = Modifier.padding(start = FutureDimens.spacingXxl, end = FutureDimens.spacingXxl, bottom = FutureDimens.spacingLg),
    )
}

@Composable
fun StopwatchScreen(theme: FutureTheme, onBack: () -> Unit) {
    val laps = StopwatchState.laps
    val snackbar = com.future.sharednav.components.rememberFutureSnackbarState()
    // אותה תקלת "אין פוקוס" שתועדה ותוקנה במחשבון/ממיר יחידות - ראו שם.
    val focusRequester = remember { FocusRequester() }
    val secondaryFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // רשימת ההקפות עם מפתחות: הקפה חדשה נכנסת בראש. בלי גלילה יזומה, LazyColumn
    // עם מפתחות היה נשאר על ההקפה הקודמת והחדשה הייתה מוסתרת מעליה.
    val lapListState = androidx.compose.foundation.lazy.rememberLazyListState()
    // CLK-D06/D07: אחרי "התחל" הפוקוס עובר ל"הקפה" (OK שני לא עוצר בטעות), ואחרי "איפוס" חוזר ל"התחל".
    fun focusAfterFrame(requester: FocusRequester) {
        scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { requester.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        // ניסיון חוזר: בקשה לפני שהרכיב מחובר נכשלת, ובלי זה המסך נפתח בלי פוקוס.
        repeat(6) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { focusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    LaunchedEffect(StopwatchState.isRunning) {
        while (StopwatchState.isRunning) {
            StopwatchState.displayedElapsed = StopwatchState.elapsedBeforeStart + (android.os.SystemClock.elapsedRealtime() - StopwatchState.startedAtElapsedRealtime)
            delay(30)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolsHeader(title = tr("שעון עצר"), theme = theme, onBack = onBack)

                Box(modifier = Modifier.fillMaxWidth().padding(vertical = FutureDimens.spacingXl), contentAlignment = Alignment.Center) {
                    ElapsedText(theme)
                }

                // סיבוב השניות מתחת לשעון (ui_kits/clock). המספרים הגדולים
                // משתנים לאט מכדי למסור "רץ" במבט חטוף; הפס עושה את זה.
                if (StopwatchState.isRunning) {
                    ElapsedProgress(theme)
                }

                // כפתורי המערכת (Button.jsx) - גלולה אטומה 44dp, ולא העיגולים
                // השקופים של 84dp שהיו כאן: אלה לא היו בדיזיין סיסטם ולקחו
                // חצי מגובה המסך, כך שכמעט לא נשאר מקום לרשימת ההקפות.
                ClockActionRow(
                    primaryLabel = if (StopwatchState.isRunning) tr("עצור") else tr("התחל"),
                    primaryVariant = if (StopwatchState.isRunning) FutureButtonVariant.Destructive else FutureButtonVariant.Primary,
                    onPrimary = {
                        if (StopwatchState.isRunning) {
                            StopwatchState.elapsedBeforeStart = StopwatchState.displayedElapsed
                            StopwatchState.isRunning = false
                        } else {
                            StopwatchState.startedAtElapsedRealtime = android.os.SystemClock.elapsedRealtime()
                            StopwatchState.isRunning = true
                            focusAfterFrame(secondaryFocus)
                        }
                    },
                    secondaryLabel = if (StopwatchState.isRunning) tr("הקפה") else tr("איפוס"),
                    onSecondary = {
                        if (StopwatchState.isRunning) {
                            val atTop = lapListState.firstVisibleItemIndex == 0 && lapListState.firstVisibleItemScrollOffset == 0
                            laps.add(0, StopwatchState.displayedElapsed)
                            if (atTop) scope.launch { lapListState.scrollToItem(0) }
                        } else {
                            StopwatchState.elapsedBeforeStart = 0L
                            StopwatchState.displayedElapsed = 0L
                            laps.clear()
                            focusAfterFrame(focusRequester)
                        }
                    },
                    theme = theme,
                    primaryFocus = focusRequester,
                    secondaryFocus = secondaryFocus,
                )

                if (laps.isNotEmpty()) {
                    LazyColumn(
                        state = lapListState,
                        modifier = Modifier.weight(1f).padding(top = FutureDimens.spacingLg),
                        contentPadding = PaddingValues(horizontal = FutureDimens.spacingXl, vertical = FutureDimens.spacingXs),
                    ) {
                        // מפתח = מספר ההקפה (ייחודי ויציב; הקפה חדשה נכנסת בראש הרשימה).
                        itemsIndexed(laps, key = { index, _ -> laps.size - index }) { index, lap ->
                            LapRow(lapLabel = tr("הקפה {0}", laps.size - index), time = formatElapsed(lap), theme = theme)
                        }
                    }
                }
            }
            FutureSnackbarHost(snackbar, theme)
        }
    }
    ClockShortcutMenu(route = ClockRoute.Stopwatch, title = tr("שעון עצר"), theme = theme, onMessage = snackbar::show)
}
