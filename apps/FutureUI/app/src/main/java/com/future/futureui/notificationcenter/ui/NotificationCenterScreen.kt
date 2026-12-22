package com.future.futureui.notificationcenter.ui

import com.future.sharednav.i18n.tr
import com.future.futureui.utils.safeText
import com.future.sharednav.theme.FutureMotion
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.FutureShapes
import com.future.sharednav.focus.bringIntoViewOnFocus

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Drawable
import android.service.notification.StatusBarNotification
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.future.futureui.controlcenter.service.MediaControlService
import com.future.futureui.controlcenter.ui.components.focusEffect
import com.future.futureui.controlcenter.ui.components.HeaderActionButton
import com.future.futureui.controlcenter.ui.components.SystemGlass
import com.future.futureui.utils.cascadeIn
import com.future.sharednav.icons.FutureIcons
import com.future.futureui.notificationcenter.logic.NotificationCenterManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import com.future.sharednav.focus.animateFocusColor
import androidx.compose.runtime.getValue

/**
 * מסך מרכז ההתראות הראשי - מציג רשימת התראות, שעון, תאריך וכפתורי פעולה בתחתית.
 */
@Composable
fun NotificationCenterScreen(
    modifier: Modifier = Modifier,
    wallpaper: ImageBitmap? = null,
    manager: NotificationCenterManager? = null,
    onSwitchToControlCenter: () -> Unit = {},
    /** פתיחה/סגירה בשליטת השירות - כך היציאה רצה לפני שהחלון מוסר. */
    motion: com.future.futureui.utils.OverlayMotion? = null,
    onExitFinished: () -> Unit = {},
) {
    val context = LocalContext.current
    val ncManager = manager ?: remember { NotificationCenterManager(context) }

    var currentTime by remember { mutableStateOf("") }
    var currentDate by remember { mutableStateOf("") }

    val hebrewDateFormat = remember {
        android.icu.text.DateFormat.getDateInstance(
            android.icu.text.DateFormat.FULL,
            android.icu.util.ULocale.forLanguageTag("he-IL-u-ca-hebrew")
        )
    }

    // עדכון זמן ותאריך ורענון התראות כל 30 שניות
    // פורמט השעה לפי הגדרת 12/24 של המערכת (F18)
    val timePattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    LaunchedEffect(timePattern) {
        while (true) {
            val now = Calendar.getInstance().time
            currentTime = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
            currentDate = hebrewDateFormat.format(now)
            // השעון מתעדכן בגבול הדקה ולא עם פיגור של עד חצי דקה
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        }
    }

    // התראה שנוספה/הוסרה מרעננת את הרשימה מיד (F30 / SU-08); בנוסף רענון כל 30 שניות כגיבוי
    // הקריאה עצמה ב-thread רקע (refreshNotifications); ה-tick כבר מקובץ בשירות (250ms).
    LaunchedEffect(MediaControlService.changeTick.intValue) {
        ncManager.refreshNotifications()
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000 * 30)
            ncManager.refreshNotifications()
        }
    }

    val isDarkBackground = wallpaper != null
    val textColor = if (isDarkBackground) Color.White else Color.Black
    val subTextColor = if (isDarkBackground) Color.White.copy(alpha = 0.88f) else Color(0xFF48484A)

    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { isVisible = true }

    // בלי בקשת פוקוס ראשונית, אף התראה לא ממוקדת כשהמסך נפתח - ואז מקשי השלט
    // (מחיקה, פתיחה, מעבר ל-Control Center) לא מגיעים לשום מקום.
    val initialFocusRequester = remember { FocusRequester() }
    // כשאין התראות בכלל, אין פריט ראשון לממקד - וכתוצאה מכך גם כפתורי הפעולה
    // התחתונים ("נקה הכל"/"השתק") נשארים בלתי-נגישים לחלוטין. ממקדים את הראשון
    // מביניהם באופן מפורש במקרה הזה.
    val clearAllFocusRequester = remember { FocusRequester() }
    var clearArmed by remember { mutableStateOf(false) }
    LaunchedEffect(clearArmed) {
        if (clearArmed) {
            delay(4000)
            clearArmed = false
        }
    }
    // המפתח הוא "האם הרשימה ריקה" ולא גודלה: הוספה/הסרה של התראה לא מקפיצה את
    // הפוקוס לראש הרשימה (SU-07)
    val hasNotifications = ncManager.notifications.isNotEmpty()
    LaunchedEffect(isVisible, hasNotifications) {
        if (isVisible && hasNotifications) {
            delay(150)
            try { initialFocusRequester.requestFocus() } catch (e: Exception) {
                android.util.Log.w("NotificationCenterScree", "NotificationCenterScreen failed", e)
            }
        }
    }
    LaunchedEffect(isVisible, hasNotifications) {
        if (isVisible && !hasNotifications) {
            delay(150)
            try { clearAllFocusRequester.requestFocus() } catch (e: Exception) {
                android.util.Log.w("NotificationCenterScree", "NotificationCenterScreen failed", e)
            }
        }
    }

    // הגל של הפתיחה רץ רק על הכרטיסים שגלויים ברגע הפתיחה. כרטיס שגוללים אליו
    // אחר כך, או התראה חדשה שמגיעה כשהמסך פתוח, לא "צונחים" שוב.
    var openWaveDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(OPEN_WAVE_WINDOW_MS)
        openWaveDone = true
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection,
        com.future.futureui.controlcenter.ui.components.LocalOverlayIsDark provides isDarkBackground,
    ) {
        // אותה שכבה ואותה תנועה כמו מרכז הבקרה: השכבה נופלת מהקצה העליון בקפיץ
        // layer (או נכנסת מהצד כשעוברים אליה ממרכז הבקרה), והכותרת והכרטיסים
        // נכנסים בגל (cascadeIn) - graphicsLayer בלבד, בלי מדידה מחדש של הרשימה.
        // קודם כל כרטיס נכנס ב-AnimatedVisibility משלו (הגדלה מ-0.85, החלקה של חצי
        // גובה ו-fade) אחרי שהשכבה כבר נחתה, וזה נראה כמו שתי אנימציות שלא מסונכרנות.
        val overlay = motion ?: remember { com.future.futureui.utils.OverlayMotion().also { it.enter() } }
        if (motion != null) com.future.futureui.utils.OverlayExitWatcher(motion, onExitFinished)
        AnimatedVisibility(
            visibleState = overlay.visible,
            enter = overlay.enterTransition(),
            exit = overlay.exitTransition(),
        ) {
            Box(modifier = modifier.fillMaxSize()) {
                // אותו רקע כמו מרכז הבקרה: הטפט מטושטש ושכבה לבנה שקופה מעליו
                if (wallpaper != null) {
                    Image(
                        bitmap = wallpaper,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().blur(40.dp),
                        contentScale = ContentScale.Crop
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (wallpaper != null) Color.White.copy(alpha = 0.2f)
                            else Color(0xCCFFFFFF)
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = com.future.futureui.statusbar.logic.StatusBarLayoutManager.HEIGHT_DP.dp)
                        .padding(vertical = 4.dp)
                ) {
                    // כותרת כמו במרכז הבקרה: שעה ותאריך בצד אחד, כפתורי הפעולה בצד השני
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).cascadeIn(0),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = currentTime,
                                fontSize = FutureTypography.display,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                style = androidx.compose.ui.text.TextStyle(
                                    shadow = androidx.compose.ui.graphics.Shadow(color = Color.Black.copy(alpha = 0.3f), blurRadius = 8f)
                                )
                            )
                            Text(
                                // OK ראשון על "נקה הכל" רק מזהיר, והאזהרה מופיעה כאן במקום התאריך
                                text = if (clearArmed) "לחצו OK שוב כדי לנקות הכל" else currentDate,
                                fontSize = FutureTypography.caption,
                                color = if (clearArmed) textColor else subTextColor,
                                fontWeight = if (clearArmed) FontWeight.SemiBold else FontWeight.Normal,
                                style = androidx.compose.ui.text.TextStyle(
                                    shadow = androidx.compose.ui.graphics.Shadow(color = Color.Black.copy(alpha = 0.3f), blurRadius = 8f)
                                )
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeaderActionButton(
                                icon = FutureIcons.Delete,
                                color = textColor,
                                iconColor = if (clearArmed) Color.Red else null,
                                focusRequester = clearAllFocusRequester,
                                // OK ראשון רק מזהיר, שני (תוך 4 שניות) מנקה - כמו בתפריט הכיבוי (F29)
                                onClick = {
                                    if (clearArmed || !hasNotifications) {
                                        clearArmed = false
                                        ncManager.clearAll()
                                    } else {
                                        clearArmed = true
                                    }
                                },
                            )
                            HeaderActionButton(
                                icon = if (ncManager.controlManager.isDndOn) FutureIcons.NotificationsOff else FutureIcons.Notifications,
                                color = textColor,
                                onClick = { ncManager.toggleDnd() },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        // השוליים בתוך הרשימה ולא סביבה: הרשימה חותכת בגבולות שלה, וכרטיס
                        // ממוקד גדל מעט - בלי מקום סביבו הטבעת נחתכה בצדדים ובכרטיס הראשון.
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
                    ) {
                        if (ncManager.notifications.isEmpty()) {
                            item(key = "empty") {
                                Box(
                                    modifier = Modifier.fillParentMaxSize().cascadeIn(1),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tr("אין התראות חדשות"),
                                        color = subTextColor,
                                        fontSize = FutureTypography.bodyLarge
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(ncManager.notifications, key = { _, sbn -> sbn.key }) { index, sbn ->
                                // גל רק ב-4 הכרטיסים הראשונים ורק בפתיחה
                                val waveIndex = remember { if (!openWaveDone && index < 4) index + 1 else -1 }
                                // מחיקה: הכרטיס עף הצידה ודועך (graphicsLayer), ורק אז יוצא
                                // מהרשימה. animateItem מזיז את הכרטיסים שמתחתיו למעלה בקפיץ,
                                // במקום shrinkVertically שמדד מחדש את כל הרשימה בכל פריים.
                                val dismiss = remember { Animatable(0f) }
                                var isDismissing by remember { mutableStateOf(false) }
                                LaunchedEffect(isDismissing) {
                                    if (isDismissing) {
                                        dismiss.animateTo(1f, FutureMotion.exit())
                                        ncManager.dismissNotification(sbn)
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = FutureMotion.enter(),
                                            placementSpec = FutureMotion.Springs.layerOffset,
                                            fadeOutSpec = FutureMotion.exit(),
                                        )
                                        .then(if (waveIndex > 0) Modifier.cascadeIn(waveIndex) else Modifier)
                                        .graphicsLayer {
                                            val p = dismiss.value
                                            translationX = p * size.width
                                            alpha = 1f - p
                                        }
                                ) {
                                    NotificationItem(
                                        sbn = sbn,
                                        onSwitchToControlCenter = onSwitchToControlCenter,
                                        onDismiss = { isDismissing = true },
                                        onOpen = { ncManager.launchApp(sbn.packageName) },
                                        onMuteApp = { ncManager.openNotificationSettings(sbn.packageName) },
                                        textColor = textColor,
                                        subTextColor = subTextColor,
                                        isDarkBackground = isDarkBackground,
                                        focusRequester = if (index == 0) initialFocusRequester else null
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** כמה זמן אחרי הפתיחה כרטיס חדש עוד מצטרף לגל (אחר כך הוא מופיע בלי גל). */
private const val OPEN_WAVE_WINDOW_MS = 400L

/**
 * פריט התראה בודד ברשימה
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationItem(
    sbn: StatusBarNotification,
    onSwitchToControlCenter: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onMuteApp: () -> Unit,
    textColor: Color,
    subTextColor: Color,
    isDarkBackground: Boolean = false,
    focusRequester: FocusRequester? = null
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    var isExpanded by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var selectedOptionIndex by remember { mutableStateOf(0) }

    val n = sbn.notification
    val title = n.safeText(Notification.EXTRA_TITLE)?.toString() ?: ""
    val text = n.safeText(Notification.EXTRA_TEXT)?.toString() ?: ""

    // הפעולות האמיתיות שההתראה הביאה איתה מהאפליקציה המקורית (למשל "ענה"/"דחה"
    // בהתראת שיחה, או "סמן כנקרא") - בלי RemoteInput כי אין מקלדת מגע להקליד תשובה.
    data class NotificationOption(val label: String, val isDestructive: Boolean = false, val action: () -> Unit)
    val notificationActions = remember(sbn.key) {
        n.actions?.filter { it.remoteInputs.isNullOrEmpty() }?.take(2) ?: emptyList()
    }
    val options = remember(notificationActions) {
        buildList {
            notificationActions.forEach { act ->
                add(NotificationOption(label = act.title?.toString() ?: "") {
                    try { act.actionIntent?.send() } catch (e: PendingIntent.CanceledException) {
                        android.util.Log.w("NotificationCenterScree", "NotificationItem failed", e)
                    }
                })
            }
            // פותח את הגדרות ההתראות של האפליקציה (לא משתיק בעצמו) - התווית תואמת (SU-35)
            add(NotificationOption(label = "הגדרות התראות", isDestructive = true) { onMuteApp() })
            add(NotificationOption(label = tr("חזור")) { })
        }
    }
    LaunchedEffect(showOptions) { if (showOptions) selectedOptionIndex = 0 }
    // האפשרויות מסודרות בכיוון השפה: בעברית הבאה בתור נמצאת משמאל.
    val leftStep = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) 1 else -1

    // מקש Options הפיזי נחסם ברמת המערכת (StatusBarAccessibilityService) ולעולם לא
    // מגיע כ-Key.Menu לכאן - זו הדרך האמיתית שהוא פותח/סוגר את תפריט האפשרויות של
    // ההתראה הממוקדת. משודר גלובלית, אז כל שורה בודקת את הפוקוס שלה בעצמה.
    com.future.sharednav.nav.onOptionsKeyPress {
        if (isFocused) showOptions = if (showOptions) false else true
    }

    // שם האפליקציה מהמטמון המשותף - refreshNotifications כבר טען אותו ב-thread רקע,
    // כך שכאן (על ה-main) זו כמעט תמיד רק קריאה מהזיכרון.
    val appName = remember(sbn.packageName) {
        com.future.futureui.utils.AppIconCache.label(context, sbn.packageName)
    }

    // אייקון האפליקציה: מהמטמון, ואם אין - נטען ב-thread רקע
    var appIcon by remember(sbn.packageName) {
        mutableStateOf(com.future.futureui.utils.AppIconCache.cachedIcon(sbn.packageName, NOTIFICATION_ICON_PX))
    }
    LaunchedEffect(sbn.packageName) {
        if (appIcon == null) {
            appIcon = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.future.futureui.utils.AppIconCache.icon(context, sbn.packageName, NOTIFICATION_ICON_PX)
            }
        }
    }

    // אותה זכוכית ואותה צורה כמו הגלולות והרשת במרכז הבקרה (SystemGlass)
    val shape = SystemGlass.shape
    val legibilityShadow = androidx.compose.ui.graphics.Shadow(color = Color.Black.copy(alpha = 0.35f), blurRadius = 6f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .focusEffect(isFocused, shape, focusedScale = 1.02f)
            .clip(shape)
            // אחרי focusEffect: animateContentSize חותך לגודל המקורי, ומבחוץ הוא חתך
            // את הטבעת של הכרטיס המוגדל.
            .animateContentSize(animationSpec = tween(FutureMotion.DurationStandard))
            // סימון אחד בלבד: הטבעת של focusEffect. קודם נוספה עליה עוד מסגרת אפורה
            // של 2dp, כך שכרטיס ממוקד קיבל שתי טבעות זו בתוך זו.
            .background(SystemGlass.panel)
            .border(SystemGlass.hairlineWidth, SystemGlass.hairline, shape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onKeyEvent { event ->
                if (!isFocused) return@onKeyEvent false
                if (showOptions) {
                    when (event.key) {
                        // ניווט בין הפעולות הזמינות בתפריט
                        Key.DirectionLeft -> {
                            if (event.type == KeyEventType.KeyDown) {
                                selectedOptionIndex = (selectedOptionIndex + leftStep + options.size) % options.size
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            if (event.type == KeyEventType.KeyDown) {
                                selectedOptionIndex = (selectedOptionIndex - leftStep + options.size) % options.size
                            }
                            true
                        }
                        // OK קצר - הפעלת הפעולה המסומנת (למשל "ענה" בהתראת שיחה)
                        Key.DirectionCenter, Key.Enter -> {
                            if (event.type == KeyEventType.KeyUp && event.nativeKeyEvent.repeatCount == 0) {
                                options.getOrNull(selectedOptionIndex)?.action?.invoke()
                                showOptions = false
                            }
                            true
                        }
                        Key.Menu -> {
                            if (event.type == KeyEventType.KeyUp) showOptions = false
                            true
                        }
                        else -> false
                    }
                } else {
                    when (event.key) {
                        // כפתור OK ארוך - פתיחת האפליקציה שמקורה בהתראה
                        Key.DirectionCenter, Key.Enter -> {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 8) {
                                onOpen()
                                return@onKeyEvent true
                            }
                            false
                        }
                        // חץ שמאל ארוך - מעבר למרכז הבקרה
                        Key.DirectionLeft -> {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 8) {
                                onSwitchToControlCenter()
                                return@onKeyEvent true
                            }
                            false
                        }
                        // חץ ימין ארוך - מחיקת ההתראה הזו. בכוונה לא מגיבים ללחיצה קצרה/בודדת:
                        // חץ ימין הוא גם מקש ניווט רגיל, ולחיצה קצרה בטעות לא אמורה למחוק
                        // התראה בלי אפשרות ביטול. דורשים החזקה (כמו יתר הפעולות הארוכות כאן).
                        Key.DirectionRight -> {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount > 8) {
                                onDismiss()
                                return@onKeyEvent true
                            }
                            false
                        }
                        // מקש Options (Menu) - פתיחת תפריט אפשרויות/פעולות
                        Key.Menu -> {
                            if (event.type == KeyEventType.KeyUp) {
                                showOptions = true
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
            // לפני clickable (יעד הפוקוס) - אחרת הוא לא רואה את הפוקוס ולא גולל לכרטיס
            .bringIntoViewOnFocus()
            // לחיצה רגילה - הרחבה/צמצום של פרטי ההתראה
            .clickable(interactionSource = interactionSource, indication = null, onClick = {
                if (showOptions) showOptions = false else isExpanded = !isExpanded
            })
            // ריווח כמו בגלולות של מרכז הבקרה: העיגול 6dp מהקצה
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        // מעבר חלק (fade צולב) בין תוכן ההתראה הרגיל לתפריט האפשרויות, במקום
        // חיתוך קשה - כך שפתיחת/סגירת התפריט מרגישה כמו טרנזישן מכוון ולא כמו
        // "קפיצה" של הממשק.
        Crossfade(targetState = showOptions, animationSpec = tween(FutureMotion.DurationStandard), label = "notificationItemContent") { optionsVisible ->
            if (optionsVisible) {
                // תפריט אפשרויות (Overlay) - פעולות אמיתיות מההתראה + השתקה/חזרה,
                // ניתנות לניווט בין הכפתורים עם חצי כיוון ובחירה עם OK.
                // שורה שנשברת: עם שתי פעולות של האפליקציה הכפתורים לא נכנסים בשורה אחת.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    options.forEachIndexed { index, option ->
                        val isSelected = index == selectedOptionIndex
                        val baseColor = if (option.isDestructive) Color.Red.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.2f)
                        Text(
                            text = option.label,
                            color = textColor,
                            fontSize = FutureTypography.summary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.ui.text.TextStyle(shadow = legibilityShadow),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(baseColor)
                                .then(
                                    if (isSelected) Modifier.border(1.5.dp, Color.White, CircleShape) else Modifier
                                )
                                .clickable {
                                    option.action()
                                    showOptions = false
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // אייקון האפליקציה (בצד ימין ב-RTL)
                    // עיגול 40dp כמו המתגים במרכז הבקרה
                    Box(
                        modifier = Modifier
                            .size(SystemGlass.chipSize)
                            .clip(CircleShape)
                            .background(SystemGlass.chipOff),
                        contentAlignment = Alignment.Center
                    ) {
                        if (appIcon != null) {
                            Image(
                                bitmap = appIcon!!,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(FutureIcons.Notifications, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    // תוכן ההתראה: שם אפליקציה ותקציר הודעה
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp, top = 4.dp, bottom = 4.dp)) {
                        Text(
                            // שם האפליקציה פעם אחת: כותרת זהה לשם (או שמתחילה בו) לא מוכפלת (N-03)
                            text = when {
                                title.isBlank() -> appName
                                title.equals(appName, ignoreCase = true) -> appName
                                title.startsWith("$appName:", ignoreCase = true) -> title
                                else -> "$appName: $title"
                            },
                            fontSize = FutureTypography.body,
                            fontWeight = FontWeight.Bold,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.ui.text.TextStyle(shadow = legibilityShadow)
                        )
                        Text(
                            text = text,
                            fontSize = FutureTypography.summary,
                            color = subTextColor,
                            maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            style = androidx.compose.ui.text.TextStyle(shadow = legibilityShadow)
                        )
                    }
                }
            }
        }
    }
}

/** גודל אייקון האפליקציה בשורת התראה (פיקסלים) - גם המטמון נטען בגודל הזה. */
internal const val NOTIFICATION_ICON_PX = 64
