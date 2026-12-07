package com.future.dialer.ui.incall

import com.future.sharednav.i18n.tr
import androidx.compose.material.icons.rounded.Sms

import com.future.sharednav.icons.FutureIcons

import android.telecom.Call
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.dialer.R
import com.future.dialer.ui.CallFormat
import com.future.dialer.ui.requestFocusWhenAttached
import com.future.sharednav.components.FutureActionCell
import com.future.sharednav.components.FutureAvatar
import com.future.sharednav.components.FutureButton
import com.future.sharednav.components.FutureButtonVariant
import com.future.sharednav.components.FutureMenuRow
import com.future.sharednav.components.FutureOptionsMenu
import com.future.sharednav.theme.FutureDimens
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.LocalFutureTheme
import com.future.sharednav.theme.mutedTextColor
import com.future.sharednav.theme.rememberFutureType
import com.future.sharednav.theme.sectionHeaderColor

/**
 * מסכי השיחה (ui_kits/calls): שיחה נכנסת, שיחה פעילה, וסיום שיחה.
 *
 * - נכנסת: אווטאר, שם ומספר, ו"ענה" / "דחה" ככפתורים מלאים. מקש התפריט
 *   פותח הודעה מהירה, ושליחה שלה דוחה את השיחה.
 * - פעילה: מונה זמן, אריחי פקד בשתי עמודות (השתק, רמקול, המתנה, מקלדת,
 *   הקלטה, הודעה) ו"סיים שיחה". חזרה ממזערת - השיחה ממשיכה עם פס בראש
 *   שאר המסכים; מקש הניתוק מנתק.
 * - סיום: המשך השיחה, "התקשר שוב" / "חזור ליומן". רק לשיחה שנענתה - שיחה
 *   שנדחתה או לא נענתה חוזרת ישר ליומן.
 */
@Composable
fun InCallScreen(
    name: String,
    phoneNumber: String,
    viewModel: InCallViewModel,
    onCallEnded: () -> Unit,
    onCallAgain: (String) -> Unit,
) {
    val theme = LocalFutureTheme.current
    val context = LocalContext.current
    val callState by viewModel.callState.collectAsState()
    val isRinging by viewModel.isRinging.collectAsState()
    val duration by viewModel.callDuration.collectAsState()
    val quickMessage by viewModel.isQuickMessageVisible.collectAsState()

    // אחרי שהשיחה נגמרת callState הוא null והמשך מתאפס - שומרים את מה שהיה.
    // rememberSaveable: יצירה מחדש של הפעילות (סיבוב, הריגה ברקע) לא תשכח שהשיחה נענתה.
    var wasAnswered by rememberSaveable { mutableStateOf(false) }
    var lastDuration by rememberSaveable { mutableStateOf(0L) }
    var ended by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(callState, duration) {
        if (callState == Call.STATE_ACTIVE || callState == Call.STATE_HOLDING) wasAnswered = true
        if (duration > 0) lastDuration = duration
    }
    LaunchedEffect(Unit) { viewModel.startDurationTimer() }
    LaunchedEffect(callState) {
        if (callState == null) {
            viewModel.closeQuickMessage()
            viewModel.clearDtmfDigits()
            if (wasAnswered) ended = true else onCallEnded()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        // מסך השיחה בולע את כל המקשים שלא הגיעו לכפתור בפוקוס: כך מסך איש הקשר
        // שמתחתיו (עם כפתור "התקשר") לא מקבל OK ולא מחייג שיחה נוספת.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(theme.backgroundColor)
                .onKeyEvent { event -> !passesThrough(event.nativeKeyEvent.keyCode) },
        ) {
            when {
                ended -> EndedCall(
                    name = name,
                    phoneNumber = phoneNumber,
                    duration = lastDuration,
                    theme = theme,
                    onCallAgain = { onCallAgain(phoneNumber) },
                    onBackToLog = onCallEnded,
                )
                isRinging -> IncomingCall(
                    name = name,
                    phoneNumber = phoneNumber,
                    theme = theme,
                    onAnswer = viewModel::answer,
                    onReject = viewModel::reject,
                )
                else -> ActiveCall(
                    name = name,
                    phoneNumber = phoneNumber,
                    callState = callState,
                    duration = duration,
                    viewModel = viewModel,
                    theme = theme,
                    onHoldUnsupported = {
                        Toast.makeText(context, tr("השיחה לא תומכת בהמתנה"), Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    if (quickMessage && !ended) {
        FutureOptionsMenu(theme = theme, onDismissRequest = viewModel::closeQuickMessage, header = tr("הודעה מהירה")) {
            InCallViewModel.quickMessages.forEach { message ->
                FutureMenuRow(message, null, theme, onClick = {
                    // בשיחה מצלצלת ההודעה היא התשובה - שולחים ודוחים.
                    val rejecting = isRinging
                    viewModel.sendQuickMessage(context, phoneNumber, message)
                    if (rejecting) viewModel.reject()
                })
            }
        }
    }
}

// ---------------------------------------------------------------- נכנסת

@Composable
private fun IncomingCall(
    name: String,
    phoneNumber: String,
    theme: FutureTheme,
    onAnswer: () -> Unit,
    onReject: () -> Unit,
) {
    val type = rememberFutureType()
    val answer = remember { FocusRequester() }
    LaunchedEffect(Unit) { answer.requestFocusWhenAttached() }
    // שיחה מצלצלת נשארת עד מענה או דחייה, כמו בטלפון אמיתי.
    BackHandler(enabled = true) {}

    Column(
        modifier = Modifier.fillMaxSize().padding(FutureDimens.spacingXl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.padding(top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm),
        ) {
            Text(
                stringResource(R.string.incoming_call),
                color = theme.mutedTextColor,
                fontSize = type.label,
                letterSpacing = FutureTypography.trackingSection,
            )
            CallerAvatar(name, phoneNumber, theme, IncomingAvatar)
            // מספר בלי שם מוצג מתוך RTL - בלי זה התווים מתהפכים.
            CompositionLocalProvider(LocalLayoutDirection provides if (name == phoneNumber) LayoutDirection.Ltr else LayoutDirection.Rtl) {
                Text(
                    name,
                    color = theme.textColor,
                    fontSize = type.display,
                    fontWeight = FutureTypography.weightBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
            if (name != phoneNumber) Number(phoneNumber, theme)
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm),
        ) {
            FutureButton(stringResource(R.string.answer), theme, onAnswer, fillMaxWidth = true, focusRequester = answer)
            FutureButton(stringResource(R.string.decline), theme, onReject, variant = FutureButtonVariant.Destructive, fillMaxWidth = true)
        }
    }
}

// ---------------------------------------------------------------- פעילה

@Composable
private fun ActiveCall(
    name: String,
    phoneNumber: String,
    callState: Int?,
    duration: Long,
    viewModel: InCallViewModel,
    theme: FutureTheme,
    onHoldUnsupported: () -> Unit,
) {
    val type = rememberFutureType()
    val context = LocalContext.current
    val isMuted by viewModel.isMuted.collectAsState()
    val isSpeakerOn by viewModel.isSpeakerOn.collectAsState()
    val isOnHold by viewModel.isOnHold.collectAsState()
    val isRecording by viewModel.isRecording.collectAsState()
    val isDialpadVisible by viewModel.isDialpadVisible.collectAsState()
    val quickMessage by viewModel.isQuickMessageVisible.collectAsState()
    val dtmfDigits by viewModel.dtmfDigits.collectAsState()

    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusWhenAttached() }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = FutureDimens.spacingMd, bottom = FutureDimens.spacingMd),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingXs),
        ) {
            // המסך הוא 320x480dp: עם המקלדת פתוחה האווטאר מפנה מקום לספרות
            if (!isDialpadVisible) CallerAvatar(name, phoneNumber, theme, ActiveAvatar)
            // מספר בלי שם מוצג מתוך RTL - בלי זה התווים מתהפכים.
            CompositionLocalProvider(LocalLayoutDirection provides if (name == phoneNumber) LayoutDirection.Ltr else LayoutDirection.Rtl) {
                Text(
                    name,
                    color = theme.textColor,
                    fontSize = type.screenTitle,
                    fontWeight = FutureTypography.weightBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = FutureDimens.screenPadding),
                )
            }
            // "מתקשר" רק עד המענה. המונה רץ מרגע שהשיחה התחברה, ולכן הוא גם מסמן
            // חיבור - מצב השיחה לבדו נשאר לפעמים "מתקשר" אחרי שהשיחה כבר פעילה.
            val connected = callState == Call.STATE_ACTIVE || duration > 0
            val dialing = !connected && (callState == Call.STATE_DIALING || callState == Call.STATE_CONNECTING)
            val status = when {
                isOnHold -> tr("בהמתנה")
                connected -> "בשיחה"
                dialing -> stringResource(R.string.dialing)
                else -> null
            }
            // מצב ומונה בשורה אחת - קודם שתי שורות נפרדות, וחסר המקום דחס את האריחים
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm)) {
                if (status != null) Text(status, color = theme.mutedTextColor, fontSize = type.body)
                if (!isOnHold && !dialing) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(CallFormat.duration(duration), color = theme.successColor, fontSize = type.body)
                    }
                }
            }
            if (isDialpadVisible) {
                // בתחילת המספר נחתך הסוף - מציגים את הספרות האחרונות.
                val shownDigits = if (dtmfDigits.length > DTMF_VISIBLE_DIGITS) "…" + dtmfDigits.takeLast(DTMF_VISIBLE_DIGITS) else dtmfDigits
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        shownDigits.ifEmpty { " " },
                        color = theme.textColor,
                        fontSize = type.headline,
                        maxLines = 1,
                    )
                }
            }
            if (isRecording) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(FutureIcons.FiberManualRecord, contentDescription = null, tint = theme.dangerColor, modifier = Modifier.size(12.dp))
                    Text(stringResource(R.string.recording_in_progress), color = theme.dangerColor, fontSize = type.summary)
                }
            }
        }

        // האריחים של ActionGrid בשתי עמודות. ארבעת הראשונים הם של הערכה;
        // הקלטה והודעה הם יכולות קיימות של החייגן, באותו רכיב.
        val controls = listOf(
            Control(if (isMuted) FutureIcons.MicOff else FutureIcons.Mic,
                if (isMuted) "מושתק" else stringResource(R.string.mute), isMuted) { viewModel.toggleMute() },
            Control(FutureIcons.AutoMirrored.VolumeUp, stringResource(R.string.speaker), isSpeakerOn) { viewModel.toggleSpeaker() },
            Control(if (isOnHold) FutureIcons.PlayArrow else FutureIcons.Pause,
                if (isOnHold) tr("המשך") else tr("המתנה"), isOnHold) { if (!viewModel.toggleHold()) onHoldUnsupported() },
            Control(FutureIcons.Dialpad, stringResource(R.string.keypad), isDialpadVisible) { viewModel.toggleDialpad() },
            Control(FutureIcons.FiberManualRecord,
                stringResource(if (isRecording) R.string.stop_recording else R.string.record), isRecording,
                iconColor = if (isRecording) theme.dangerColor else null) { viewModel.toggleRecording(context) },
            Control(Icons.Rounded.Sms, stringResource(R.string.send_message), quickMessage) { viewModel.toggleQuickMessage() },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // אם בכל זאת חסר גובה (מקלדת + הקלטה) האריחים נגללים, ולא נדחסים
                // מתחת ל"סיים שיחה" כמו קודם.
                .verticalScroll(rememberScrollState())
                .padding(horizontal = FutureDimens.spacingLg),
            verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm),
        ) {
            controls.chunked(2).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm)) {
                    row.forEachIndexed { i, c ->
                        FutureActionCell(
                            icon = c.icon,
                            label = c.label,
                            theme = theme,
                            onClick = c.onClick,
                            active = c.active,
                            iconColor = c.iconColor,
                            height = ControlHeight,
                            focusRequester = if (rowIndex == 0 && i == 0) first else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = FutureDimens.spacingLg, end = FutureDimens.spacingLg, top = FutureDimens.spacingSm, bottom = FutureDimens.spacingMd),
        ) {
            FutureButton(
                text = stringResource(R.string.end_call),
                theme = theme,
                onClick = viewModel::hangUp,
                variant = FutureButtonVariant.Destructive,
                fillMaxWidth = true,
            )
        }
    }
}

private class Control(
    val icon: ImageVector,
    val label: String,
    val active: Boolean,
    val iconColor: androidx.compose.ui.graphics.Color? = null,
    val onClick: () -> Unit,
)

// ---------------------------------------------------------------- סיום

@Composable
private fun EndedCall(
    name: String,
    phoneNumber: String,
    duration: Long,
    theme: FutureTheme,
    onCallAgain: () -> Unit,
    onBackToLog: () -> Unit,
) {
    val type = rememberFutureType()
    // הפוקוס הראשוני על "חזור ליומן": לחיצת OK בטעות לא מתקשרת שוב.
    val back = remember { FocusRequester() }
    LaunchedEffect(Unit) { back.requestFocusWhenAttached() }
    BackHandler(onBack = onBackToLog)

    Column(
        modifier = Modifier.fillMaxSize().padding(FutureDimens.spacingXl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingMd, Alignment.CenterVertically),
    ) {
        CallerAvatar(name, phoneNumber, theme, ActiveAvatar)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides if (name == phoneNumber) LayoutDirection.Ltr else LayoutDirection.Rtl) {
                Text(
                    name,
                    color = theme.textColor,
                    fontSize = type.screenTitle,
                    fontWeight = FutureTypography.weightBold,
                    textAlign = TextAlign.Center,
                )
            }
            Text("השיחה הסתיימה · ${CallFormat.duration(duration)}", color = theme.mutedTextColor, fontSize = type.body)
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = FutureDimens.spacingMd),
            verticalArrangement = Arrangement.spacedBy(FutureDimens.spacingSm),
        ) {
            FutureButton(tr("התקשר שוב"), theme, onCallAgain, fillMaxWidth = true)
            FutureButton(tr("חזור ליומן"), theme, onBackToLog, variant = FutureButtonVariant.Quiet, fillMaxWidth = true, focusRequester = back)
        }
    }
}

// ---------------------------------------------------------------- עזרים

/** האווטאר של המערכת; מספר בלי שם מקבל אייקון ולא "ראשי תיבות" של ספרות. */
@Composable
private fun CallerAvatar(name: String, phoneNumber: String, theme: FutureTheme, size: Dp) {
    val hasName = name.isNotBlank() && name != phoneNumber
    FutureAvatar(
        theme = theme,
        name = if (hasName) name else null,
        icon = if (hasName) null else FutureIcons.Person,
        size = size,
    )
}

/** מספר טלפון לא מתהפך בתוך שורה עברית. */
@Composable
private fun Number(phoneNumber: String, theme: FutureTheme) {
    val type = rememberFutureType()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(phoneNumber, color = theme.mutedTextColor, fontSize = type.body)
    }
}

/** 100dp - אווטאר השיחה הנכנסת (200px בערכה). */
private val IncomingAvatar = 100.dp

/**
 * 56dp - אווטאר השיחה הפעילה והסיום. היה 80dp, ויחד עם שתי שורות מצב ושלוש
 * שורות אריחים של 60dp המסך דרש כ-500dp - יותר מ-480dp של המכשיר, והאריחים
 * האחרונים נדחסו על "סיים שיחה".
 */
private val ActiveAvatar = 56.dp

/** 52dp - אריח פקד בשיחה; שש משבצות בשלוש שורות נכנסות מעל "סיים שיחה" ב-480dp. */
private val ControlHeight = 52.dp

/** כמה ספרות DTMF מוצגות - מעבר לזה מוצגות האחרונות. */
private const val DTMF_VISIBLE_DIGITS = 14

/**
 * מקשים שממשיכים לאקטיביטי ולא נבלעים במסך השיחה: BACK (ניתוק/סגירה), CALL ו-ENDCALL
 * (ענה/נתק), ספרות, * ו-# (טוני DTMF ב-MainActivity), וניווט בחצים (מעבר פוקוס בין
 * הפקדים - Compose מטפל בו רק כשהמקש לא נבלע).
 */
private fun passesThrough(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_BACK ||
        keyCode == KeyEvent.KEYCODE_CALL ||
        keyCode == KeyEvent.KEYCODE_ENDCALL ||
        keyCode == KeyEvent.KEYCODE_STAR ||
        keyCode == KeyEvent.KEYCODE_POUND ||
        keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 ||
        keyCode == KeyEvent.KEYCODE_DPAD_UP ||
        keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
        keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
        keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
