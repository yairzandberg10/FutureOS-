package com.future.tools.ui

import com.future.sharednav.i18n.tr
import com.future.sharednav.components.FutureButton
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.subtleTextColor
import com.future.sharednav.theme.mutedTextColor

import com.future.sharednav.theme.FutureTypography
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.sharednav.theme.FutureTheme
import kotlinx.coroutines.delay

private enum class PomodoroPhase(val label: String, val minutes: Int) {
    FOCUS(tr("מיקוד"), 25),
    SHORT_BREAK(tr("הפסקה קצרה"), 5),
    LONG_BREAK(tr("הפסקה ארוכה"), 15)
}

/**
 * צבע השלב מתוך פלטת הסטטוס של המערכת (היו שלושה hex, אחד מהם תכלת שאינו
 * בפלטה בכלל): מיקוד = סכנה, הפסקה = הצלחה.
 */
private fun PomodoroPhase.color(theme: FutureTheme): Color = when (this) {
    PomodoroPhase.FOCUS -> theme.dangerColor
    PomodoroPhase.SHORT_BREAK, PomodoroPhase.LONG_BREAK -> theme.successColor
}

private fun vibrate(context: android.content.Context) {
    try {
        // minSdk = 31: VibratorManager תמיד קיים
        val vibrator = (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
    } catch (e: Exception) {
        android.util.Log.w("PomodoroScreen", "vibrate failed", e)
    }
}

@Composable
fun PomodoroScreen(theme: FutureTheme, onBack: () -> Unit) {
    val context = LocalContext.current
    var phase by remember { mutableStateOf(PomodoroPhase.FOCUS) }
    var completedFocusCycles by remember { mutableIntStateOf(0) }
    var remainingMillis by remember { mutableLongStateOf(PomodoroPhase.FOCUS.minutes * 60_000L) }
    var isRunning by remember { mutableStateOf(false) }
    // הפוקוס ההתחלתי על "התחל" - הפעולה הראשית, ולא על "איפוס".
    val startFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { startFocus.requestFocus() } }

    // completed = false ב"דלג": מחזור מיקוד שדולג לא נספר כ"הושלם".
    fun startNextPhase(completed: Boolean = true) {
        val next = when (phase) {
            PomodoroPhase.FOCUS -> {
                if (completed) completedFocusCycles += 1
                // דילוג לא מזכה בהפסקה ארוכה (0 % 4 == 0 נתן אותה כבר בדילוג הראשון).
                if (completed && completedFocusCycles % 4 == 0) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK
            }
            PomodoroPhase.SHORT_BREAK, PomodoroPhase.LONG_BREAK -> PomodoroPhase.FOCUS
        }
        phase = next
        remainingMillis = next.minutes * 60_000L
        vibrate(context)
    }

    LaunchedEffect(isRunning) {
        // מפחיתים את הזמן האמיתי שעבר בין הטיקים, ולא 200ms קבועים - אחרת הטיימר מאחר מהשעון
        var last = SystemClock.elapsedRealtime()
        while (isRunning) {
            delay(200)
            val now = SystemClock.elapsedRealtime()
            remainingMillis -= now - last
            last = now
            if (remainingMillis <= 0) {
                startNextPhase()
            }
        }
    }

    fun resetAll() {
        isRunning = false
        phase = PomodoroPhase.FOCUS
        completedFocusCycles = 0
        remainingMillis = PomodoroPhase.FOCUS.minutes * 60_000L
    }

    val totalSeconds = (remainingMillis + 999) / 1000
    val minutesText = (totalSeconds / 60).coerceAtLeast(0)
    val secondsText = (totalSeconds % 60).coerceAtLeast(0)

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolsHeader(title = tr("פומודורו"), theme = theme, onBack = onBack)

                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(phase.label, color = phase.color(theme), fontSize = FutureTypography.title, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "%02d:%02d".format(minutesText, secondsText),
                            color = theme.textColor,
                            fontSize = FutureTypography.hero,
                            fontWeight = FutureTypography.weightLight,
                            fontFamily = FutureTypography.monoFamily
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(tr("מחזורי מיקוד שהושלמו: {0}", completedFocusCycles), color = theme.mutedTextColor, fontSize = FutureTypography.summary)
                    }
                }

                // התחל בשורה עליונה ברוחב מלא, ודלג/איפוס בשורה תחתונה - שלושה כפתורים בשורה
                // חתכו את התוויות ("התח", "איפו") בגלל הריפוד הפנימי של הכפתור
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = FutureDimens.screenPadding, vertical = FutureDimens.spacingXl),
                    verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm)
                ) {
                    FutureButton(
                        if (isRunning) tr("השהה") else tr("התחל"), theme, { isRunning = !isRunning },
                        fillMaxWidth = true,
                        focusRequester = startFocus,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm)
                    ) {
                        FutureButton(tr("דלג"), theme, { startNextPhase(completed = false) }, modifier = Modifier.weight(1f), variant = FutureButtonVariant.Secondary)
                        FutureButton(tr("איפוס"), theme, { resetAll() }, modifier = Modifier.weight(1f), variant = FutureButtonVariant.Secondary)
                    }
                }
            }
        }
    }
}


