package com.future.systemui.fui.lockscreen

import com.future.sharednav.i18n.tr

import com.future.systemui.fui.utils.safeText
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.ServiceManager
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.future.systemui.fui.controlcenter.logic.ControlManager
import com.future.systemui.notifications.FutureNotificationListener
import com.future.systemui.notifications.NotificationRepository
import com.future.systemui.lockscreen.LockState
import com.future.systemui.fui.lockscreen.logic.PinStore
import com.android.internal.statusbar.IStatusBarService
import com.future.systemui.fui.lockscreen.face.FaceAuthenticator
import com.future.systemui.fui.lockscreen.face.FaceStatus
import com.future.systemui.fui.lockscreen.logic.LockCatalog
import com.future.systemui.fui.lockscreen.logic.LockSettings
import com.future.systemui.fui.lockscreen.logic.LockWallpapers
import com.future.systemui.fui.lockscreen.logic.SecurityLog
import com.future.systemui.fui.lockscreen.ui.LockScreenUi
import com.future.systemui.fui.ui.theme.FutureUITheme
import com.future.systemui.fui.utils.FutureUIState
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * מסך הנעילה (גרסת SystemUI). חלון מערכת בשכבת keyguard (מעל שורת המצב, הווילון והווליום),
 * ממוקד, וכל המקשים (חוץ מווליום והפעלה, שהמערכת מטפלת בהם לפני שהם מגיעים לחלון) נתפסים
 * ב-[onKey] דרך dispatchKeyEvent של החלון - אין דרך שמקש "יברח" לאפליקציה שמתחת. מגע נבלע
 * (החלון לא NOT_TOUCHABLE). בזמן נעילה נקראת IStatusBarService.disable עם EXPAND/HOME/RECENT/
 * SEARCH/NOTIFICATION_ALERTS. בדיקת הקוד נעשית ב-FutureUI (ר' PinStore) ובשרשור נפרד.
 *
 * מקשים:
 *  - OK: פתיחה (אם הפנים זוהו / אין קוד) או מעבר להזנת קוד
 *  - ספרות: מתחילות להזין קוד ישירות
 *  - חזור / Menu קצר: הקיצור השמאלי / הימני (פנס עובד גם בלי זיהוי)
 *  - Menu ארוך: עריכת מסך הנעילה (אחרי זיהוי)
 *  - מטה/מעלה: מעבר בין ההתראות, OK פותח את ההתראה אחרי זיהוי
 */
class LockScreenController(
    private val service: Context,
    private val owner: Any, // LifecycleOwner + SavedStateRegistryOwner + ViewModelStoreOwner
    private val windowManager: WindowManager,
    private val controlManager: () -> ControlManager?,
    private val accentColor: () -> Color,
    private val bringStatusBarFront: () -> Unit,
) {
    val settings = LockSettings(service)
    /** יומן ניסיונות שגויים - קובץ נפרד, לא משפיע על בדיקת הקוד. */
    private val securityLog = SecurityLog(service)
    private val face = FaceAuthenticator(service, settings)
    private val state = LockUiState()
    private val main = Handler(Looper.getMainLooper())
    /** קטלוג הרקעים והורדת רקע נבחר - מחוץ ל-Main. */
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var view: android.view.View? = null
    private var screenOffAt = 0L
    private var pinBuffer = StringBuilder()
    private var pendingAction: (() -> Unit)? = null
    private var faceFailedThisSession = false
    private var menuLongPressFired = false
    /** בדיקת קוד מול FutureUI חוסמת - בשרשור נפרד מהטפטים. */
    private val auth = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var verifying = false
    /** עולה בכל איפוס מושב: תוצאת בדיקה שהגיעה אחרי כיבוי מסך נזרקת. */
    private var sessionGen = 0
    private var disabledApplied = false
    private val disableToken = android.os.Binder()
    private var remoteRetry = 0
    private var emergencyUntil = 0L

    /** נעול = המסך מוצג, או מושהה זמנית בשביל שיחה/שעון מעורר. */
    var locked = false
        private set
    private var suspended = false

    private val menuLongPress = Runnable {
        menuLongPressFired = true
        requestAuth { enterEdit() }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (view == null) return
            refreshDynamic()
            main.postDelayed(this, 3_000)
        }
    }

    private val lockoutTicker = object : Runnable {
        override fun run() {
            val ms = settings.pin.remainingLockoutMs()
            val secs = ((ms + 999) / 1000).toInt()
            // תחילת נעילה חדשה: זוכרים את האורך שלה בשביל פס ההתקדמות
            if (state.lockoutSeconds == 0 || secs > state.lockoutTotal) state.lockoutTotal = secs
            state.lockoutSeconds = secs
            // בלי איפוס pinError כשאין נעילה: זה מחק את 'קוד שגוי' מיד אחרי הניסיון (F01);
            // appendDigit מנקה אותו בספרה הבאה
            if (ms > 0) main.postDelayed(this, 1_000)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_SCREEN_ON -> onScreenOn()
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        service.registerReceiver(screenReceiver, filter)
        // פענוח תבניות הפנים (Keystore) ברקע, לא על ה-main thread בכל נעילה
        io.execute { runCatching { face.warmUp() } }
        // אחרי הפעלה (או קריסה של SystemUI) - נועלים מיד אם יש קוד, לפני שמסך הבית שמיש.
        // hasPin פתוח-סגור: אם עוד לא ידוע ו-FutureUI מותקן - נועלים.
        if (settings.enabled && settings.pin.hasPin()) lock() else publishState()
        refreshRemoteAsync()
    }

    /** מרענן מ-FutureUI: יש קוד / אורך / השהיה (ובלי קוד גם הגדרות). אם FutureUI לא עונה - ממשיך לנסות. */
    private fun refreshRemoteAsync() {
        auth.execute {
            val ok = runCatching { settings.pin.refresh() }.getOrDefault(false)
            main.post {
                if (ok) {
                    remoteRetry = 0
                    if (locked && state.mode != LockMode.EDIT) {
                        state.hasPin = settings.pin.hasPin()
                        state.pinLength = settings.pin.pinLength()
                        loadSettings()
                    }
                } else if (remoteRetry < 60 && (locked || suspended)) {
                    remoteRetry++
                    main.postDelayed({ refreshRemoteAsync() }, 2_000)
                }
            }
        }
    }

    fun dispose() {
        runCatching { service.unregisterReceiver(screenReceiver) }
        face.stop()
        removeWindow()
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        auth.shutdownNow()
        applyDisable(false)
    }

    // ------------------------------------------------------------------ מסך

    private fun onScreenOff() {
        screenOffAt = SystemClock.elapsedRealtime()
        face.stop()
        if (locked) {
            // שיחה פעילה: המסך נכבה מחיישן הקרבה - נשארים מפונים בשביל מסך השיחה
            if (suspended && isInCall()) return
            // המסך נכבה בזמן שהיה נעול: מתחילים מחדש (בלי זיהוי, בלי קוד חלקי).
            // isLocked חוזר ל-true גם אם היינו מפונים (אחרת המקשים לא הגיעו למסך הנעילה).
            main.removeCallbacks(callWatch)
            suspended = false
            FutureUIState.isLocked = true
            FutureUIState.isSecured = true
            publishState()
            resetSession()
            showWindow()
        } else if (settings.enabled && (settings.pin.hasPin() || settings.autoLockDelayMs == 0L)) {
            // מכשיר עם קוד ננעל מיד בכיבוי המסך (השהיית הנעילה האוטומטית חלה רק בלי קוד)
            lock()
        }
    }

    private fun onScreenOn() {
        if (!locked && settings.enabled) {
            val elapsed = SystemClock.elapsedRealtime() - screenOffAt
            if (screenOffAt != 0L && elapsed >= settings.autoLockDelayMs) lock()
        }
        if (locked && !suspended) {
            refreshDynamic()
            startFaceScan()
        }
    }

    /** להציג עכשיו (למשל מההגדרות, "נעל עכשיו"). */
    fun lock() {
        if (!settings.enabled) return
        locked = true
        suspended = false
        FutureUIState.isLocked = true
        FutureUIState.isSecured = true
        publishState()
        resetSession()
        showWindow()
        refreshRemoteAsync()
        val pm = service.getSystemService(PowerManager::class.java)
        if (pm?.isInteractive == true) startFaceScan()
    }

    /** מפרסם את המצב ל-[LockState] ול-FutureUIState, ומפעיל/מבטל את הגבלות שורת המצב. */
    private fun publishState() {
        LockState.update(FutureUIState.isLocked, FutureUIState.isSecured)
        applyDisable(FutureUIState.isSecured)
    }

    private fun applyDisable(on: Boolean) {
        if (on == disabledApplied) return
        try {
            val bar = IStatusBarService.Stub.asInterface(ServiceManager.getService("statusbar"))
            val pkg = service.packageName
            bar.disable(if (on) DISABLE_FLAGS else 0, disableToken, pkg)
            bar.disable2(if (on) DISABLE2_FLAGS else 0, disableToken, pkg)
            disabledApplied = on
        } catch (t: Throwable) {
            Log.e(TAG, "status bar disable($on) failed", t)
        }
    }

    private fun resetSession() {
        sessionGen++
        verifying = false
        val wasEditing = state.mode == LockMode.EDIT
        state.mode = LockMode.MAIN
        state.editPanel = EditPanel.NONE
        state.wallpaperLoading = null
        state.unlocking = false
        state.authenticated = false
        state.faceStatus = null
        state.focusedNotification = -1
        state.pinReason = null
        faceFailedThisSession = false
        pendingAction = null
        showFailures = 0
        clearPin()
        loadSettings()
        // עריכה שלא הסתיימה (המסך נכבה באמצע) - מבוטלת, כולל רקע שנבחר ולא נשמר
        if (wasEditing) {
            LockWallpapers.discardPending(service)
            if (view != null) loadWallpaper()
        }
    }

    private fun loadSettings() {
        state.hasPin = settings.pin.hasPin()
        state.pinLength = settings.pin.pinLength()
        state.faceEnabled = settings.faceEnabled && face.isAvailable()
        state.clockStyle = settings.clockStyle
        state.clockColor = settings.clockColor
        state.background = settings.background
        state.wallpaperId = settings.wallpaperId
        state.widgets = settings.widgets
        state.leftShortcut = settings.leftShortcut
        state.rightShortcut = settings.rightShortcut
        state.ownerMessage = settings.ownerMessage
        state.notificationPrivacy = settings.notificationPrivacy
    }

    private var showFailures = 0

    private fun showWindow() {
        if (view != null) { runCatching { refreshDynamic() }; return }
        // תקלה בטפט או בווידג'טים לא יכולה למנוע את החלון עצמו - אחרת המכשיר
        // "נעול" בלי מסך נעילה (פתוח לגמרי).
        runCatching { loadWallpaper() }.onFailure { Log.e(TAG, "wallpaper failed", it) }
        runCatching { refreshDynamic() }.onFailure { Log.e(TAG, "refresh failed", it) }
        val v = LockView(service) { onKey(it) }.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setViewTreeLifecycleOwner(owner as LifecycleOwner)
            setViewTreeSavedStateRegistryOwner(owner as SavedStateRegistryOwner)
            setViewTreeViewModelStoreOwner(owner as ViewModelStoreOwner)
            setContent {
                FutureUITheme {
                    LockScreenUi(state = state, accent = accentColor())
                }
            }
        }
        // שכבת keyguard: מעל שורת המצב, הווילון, הווליום ושאר חלונות המערכת. נופלים לסוג הבא רק אם
        // המערכת דחתה (למשל סוג שכבר קיים). בלי NOT_TOUCHABLE: מגע נבלע ולא עובר לאפליקציה שמתחת.
        var added = false
        var lastError: Throwable? = null
        for (type in WINDOW_TYPES) {
            try {
                windowManager.addView(v, lockParams(type))
                added = true
                break
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "lock window type $type rejected: ${e.javaClass.simpleName}")
            }
        }
        if (added) {
            view = v
            showFailures = 0
            runCatching { v.requestFocus() }
            bringStatusBarFront()
            main.removeCallbacks(ticker)
            main.postDelayed(ticker, 3_000)
        } else {
            Log.e(TAG, "Error showing lock screen", lastError)
            // לא נשארים נעולים-בלי-חלון: ממשיכים לנסות (backoff עד 2 שניות). שורת המצב והווילון
            // נשארים מנוטרלים בינתיים (disable).
            if (locked && !suspended) {
                showFailures++
                main.postDelayed({ if (locked && !suspended && view == null) showWindow() }, minOf(500L * showFailures, 2_000L))
            }
        }
    }

    private fun lockParams(type: Int) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        type,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            // החלון לא יעלה מקלדת
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
            // הקלטת מסך/צילום של אפליקציה אחרת לא תופסת את מסך הנעילה (התראות, הקלדת הקוד)
            WindowManager.LayoutParams.FLAG_SECURE,
        // TRANSLUCENT ולא OPAQUE: בביטול הנעילה הרקע נעלם עם התוכן ומתחת
        // מתגלה האפליקציה. כל עוד המסך נעול התוכן אטום ממילא.
        PixelFormat.TRANSLUCENT
    ).apply {
        title = "FutureLockScreen"
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    /** תופס את כל המקשים כבר ברמת החלון (ComposeView לא מקבל מקשים בעצמו). */
    // ComposeView is final, so the key-catching root is a FrameLayout that hosts it.
    private class LockView(context: Context, private val onKey: (KeyEvent) -> Boolean) : android.widget.FrameLayout(context) {
        private val compose = ComposeView(context).also { addView(it) }
        fun setContent(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent(content)
        override fun dispatchKeyEvent(event: KeyEvent): Boolean = onKey(event) || super.dispatchKeyEvent(event)
    }

    private fun removeWindow() {
        main.removeCallbacks(ticker)
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        wallpaperGen++
        state.wallpaper = null
        state.deviceWallpaper = null
        state.wallpaperCatalog.clear()
    }

    private fun unlock(action: (() -> Unit)? = null) {
        face.stop()
        locked = false
        suspended = false
        FutureUIState.isLocked = false
        FutureUIState.isSecured = false
        publishState()
        verifying = false
        state.unlocking = true
        clearPin()
        // ניסיונות שגויים מאז הפתיחה הקודמת - נלקחים עכשיו, מוצגים אחרי שהחלון ירד
        // runCatching: היומן לעולם לא יכול להשאיר את חלון הנעילה למעלה
        val unseen = runCatching { securityLog.takeUnseen() }.getOrNull()
        // אנימציית היציאה (המסך עולה ודועך) ואז מסירים את החלון
        main.postDelayed({
            if (!locked) removeWindow()
            action?.invoke()
            unseen?.let { showFailedAttemptsNotice(it) }
        }, 300)
    }

    // ---------------------------------------------------------- שיחה/מעורר

    /** שיחה נכנסת בזמן נעילה: מפנים את המסך למסך השיחה, ונועלים שוב כשהיא נגמרת. */
    fun onCallRinging() {
        // השידור הוא ציבורי: מפנים את הנעילה רק אם באמת יש שיחה (בודקים שוב אחרי
        // רגע, כי מצב הטלפוניה יכול להתעדכן מעט אחרי השידור מה-dialer).
        if (!locked || suspended) return
        if (isInCall()) { suspend(); return }
        main.postDelayed({ if (locked && !suspended && isInCall()) suspend() }, 700)
    }

    /**
     * השיחה נגמרה: אם פינינו את מסך הנעילה בשבילה - הוא חוזר מיד. בלי זה החייגן
     * (יומן, אנשי קשר, חיוג) נשאר פתוח לגמרי בלי קוד אחרי כל שיחה נכנסת.
     */
    fun onCallEnded() {
        // ACTION_CALL_ENDED מגיע כשהצלצול נגמר - גם כשענו. בודקים כל שנייה עד
        // שאין שום שיחה פעילה, ורק אז נועלים.
        main.removeCallbacks(callWatch)
        if (locked && suspended) main.post(callWatch)
    }

    private val callWatch = object : Runnable {
        override fun run() {
            if (!locked || !suspended) return
            if (isInCall()) main.postDelayed(this, 1_000) else resume()
        }
    }

    /** טלפון שנמכר (ro.futureos.locked=1): "יש שיחה" רק לפי Telecom/טלפוניה. */
    private val strictCallCheck: Boolean by lazy { com.future.systemui.security.ClosedPhoneLock.isLocked() }

    /**
     * יש שיחה (מצלצלת, מחייגת, פעילה או בהמתנה). קודם TelecomManager.isInCall (READ_PRIVILEGED_PHONE_STATE
     * או READ_PHONE_STATE), אחר כך TelephonyManager.callState, ואז MODE_IN_CALL של השמע - שרק
     * הטלפוניה יכולה לקבוע (דורש MODIFY_PHONE_STATE).
     * MODE_IN_COMMUNICATION / MODE_RINGTONE כל אפליקציה יכולה לקבוע (VoIP, הקלטה) - ולכן הם לא
     * נחשבים שיחה בטלפון שנמכר (אחרת הסוקר של checkCall היה מפנה את הנעילה). בטלפון פיתוח כמו קודם.
     */
    @Suppress("DEPRECATION")
    private fun isInCall(): Boolean {
        val telecom = runCatching {
            service.getSystemService(android.telecom.TelecomManager::class.java)?.isInCall == true
        }.getOrDefault(false)
        if (telecom) return true
        val telephony = runCatching {
            service.getSystemService(android.telephony.TelephonyManager::class.java)?.callState !=
                android.telephony.TelephonyManager.CALL_STATE_IDLE
        }.getOrDefault(false)
        if (telephony) return true
        val mode = runCatching { service.getSystemService(android.media.AudioManager::class.java)?.mode }.getOrNull()
        if (mode == android.media.AudioManager.MODE_IN_CALL) return true
        if (strictCallCheck) return false
        return mode == android.media.AudioManager.MODE_IN_COMMUNICATION ||
            mode == android.media.AudioManager.MODE_RINGTONE
    }

    /** נקרא מהסוקר של [com.future.systemui.lockscreen.LockScreenFeature]: שיחה מצלצלת בזמן נעילה מפנה את החלון. */
    fun checkCall() {
        if (locked && !suspended && isInCall()) suspend()
    }

    /** ממתין לחייגן/שעון (החלון הוסר זמנית) - הסוקר מקצר את מרווח הבדיקה. */
    val isSuspended: Boolean get() = suspended

    fun onForegroundChanged(pkg: String?, cls: String?) {
        if (!locked || pkg == null) return
        val isAlarm = pkg == CLOCK_PACKAGE && cls?.endsWith("AlarmRingActivity") == true
        if (!suspended && isAlarm) { suspend(); return }
        // חיוג חירום: מפנים רק אחרי שהחייגן באמת בחזית (עד אז החלון נשאר ומכסה)
        if (!suspended && pkg in EMERGENCY_PACKAGES && SystemClock.elapsedRealtime() < emergencyUntil) { suspend(); return }
        if (!suspended) return
        // בזמן שיחה/מעורר מותר רק מה שקשור אליהם. שעון: רק מסך הצלצול (לא רשימת
        // השעונים). FutureUI: רק חלונות overlay שלו, לא מסכי ההגדרות. כל חלון אחר
        // (ומסך הבית) מחזיר את הנעילה.
        val allowed = when (pkg) {
            // החייגן רק כל עוד יש שיחה, ורק מסך השיחה שלו (MainActivity עם מסלול incall; את
            // היומן/אנשי הקשר בזמן נעילה חוסם החייגן עצמו, ר' Dialer DeviceLock) - לא כל Activity
            // אחר של החבילה. cls כאן הוא topActivity, תמיד Activity.
            DIALER_PACKAGE -> isInCall() && (cls == null || cls == DIALER_INCALL_ACTIVITY)
            "android", "com.android.systemui" -> true
            // חיוג חירום (מקש CALL במסך הקוד) והממשק של Telecom לשיחה
            in EMERGENCY_PACKAGES -> true
            CLOCK_PACKAGE -> isAlarm || cls == null || !cls.endsWith("Activity")
            service.packageName -> cls == null || !cls.endsWith("Activity")
            else -> false
        }
        if (!allowed) resume()
    }

    private fun resume() {
        main.removeCallbacks(callWatch)
        suspended = false
        FutureUIState.isLocked = true
        FutureUIState.isSecured = true
        publishState()
        resetSession()
        showWindow()
        startFaceScan()
    }

    private fun suspend() {
        suspended = true
        FutureUIState.isLocked = false
        FutureUIState.isSecured = true
        publishState()
        face.stop()
        removeWindow()
    }

    // ------------------------------------------------------------ זיהוי פנים

    private fun startFaceScan() {
        if (!locked || suspended || state.authenticated) return
        if (!settings.faceEnabled) return
        if (!face.isAvailable()) {
            state.faceEnabled = false
            if (settings.strongAuthRequired() && settings.pin.hasPin()) {
                state.pinReason = strongAuthReason()
            }
            return
        }
        state.faceEnabled = true
        face.start(onStatus = { s ->
            if (!locked) return@start
            state.faceStatus = s
            if (s == FaceStatus.NOT_RECOGNIZED) faceFailedThisSession = true
        }, onSuccess = {
            if (!locked) return@start
            state.authenticated = true
            val action = pendingAction
            pendingAction = null
            // פעולה ממתינה (קיצור, התראה, עריכה) פותחת בעצמה אם צריך
            when {
                action != null -> action()
                state.mode == LockMode.PIN -> unlock()
                !settings.faceStayOnLock -> unlock()
                // אחרת נשארים במסך הנעילה עם מנעול פתוח (כמו אייפון) - OK פותח
            }
        })
    }

    private fun strongAuthReason(): String =
        if (settings.prefs.getInt("face_failures", 0) >= LockSettings.MAX_FACE_FAILURES) tr("יותר מדי ניסיונות זיהוי - הזן קוד")
        else tr("נדרש קוד כדי להפעיל את זיהוי הפנים")

    // --------------------------------------------------------------- מקשים

    /** true = המקש נצרך ע"י מסך הנעילה. */
    fun onKey(event: KeyEvent): Boolean {
        if (!locked || suspended) return false
        if (state.unlocking) return true
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN ||
            code == KeyEvent.KEYCODE_POWER
        ) return false

        // Menu: לחיצה ארוכה = עריכה, קצרה = הקיצור הימני
        if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                menuLongPressFired = false
                main.removeCallbacks(menuLongPress)
                if (state.mode == LockMode.MAIN) main.postDelayed(menuLongPress, 600)
            } else if (event.action == KeyEvent.ACTION_UP) {
                main.removeCallbacks(menuLongPress)
                if (!menuLongPressFired && state.mode == LockMode.MAIN) useShortcut(state.rightShortcut)
                else if (!menuLongPressFired && state.mode == LockMode.EDIT) finishEdit(save = true)
            }
            return true
        }

        if (event.action != KeyEvent.ACTION_DOWN) return true
        // ספרה שמוחזקת קצת יותר מדי שולחת ACTION_DOWN חוזרים (repeatCount > 0) - קודם כל
        // אחד מהם נוסף לקוד, והקוד הנכון נקלט כשגוי ונספר ככישלון.
        if (event.repeatCount > 0 && digitOf(code) != null) return true
        when (state.mode) {
            LockMode.PIN -> onPinKey(code)
            LockMode.EDIT -> onEditKey(code)
            LockMode.MAIN -> onMainKey(code, event.repeatCount)
        }
        return true
    }

    private fun onMainKey(code: Int, repeat: Int) {
        val digit = digitOf(code)
        if (digit != null) {
            if (state.hasPin && !state.authenticated) {
                pendingAction = null
                state.mode = LockMode.PIN
                appendDigit(digit)
            }
            return
        }
        if (repeat > 0) return
        when (code) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                val i = state.focusedNotification
                val n = state.notifications.getOrNull(i)
                if (n != null) requestAuth { openNotification(n.key, n.packageName) } else requestAuth(null)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (state.notifications.isNotEmpty()) {
                    state.focusedNotification = (state.focusedNotification + 1).coerceAtMost(state.notifications.lastIndex)
                }
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (state.focusedNotification >= 0) state.focusedNotification--
            }
            KeyEvent.KEYCODE_BACK -> {
                if (state.focusedNotification >= 0) state.focusedNotification = -1
                else useShortcut(state.leftShortcut)
            }
            KeyEvent.KEYCODE_CALL -> requestAuth { unlock { launchPackage(DIALER_PACKAGE) } }
        }
    }

    private fun onPinKey(code: Int) {
        val digit = digitOf(code)
        when {
            digit != null -> appendDigit(digit)
            // חיוג חירום תמיד זמין, גם בהשהיית כישלונות
            code == KeyEvent.KEYCODE_CALL -> startEmergencyDialer()
            code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DEL -> {
                if (pinBuffer.isNotEmpty()) {
                    pinBuffer.setLength(pinBuffer.length - 1)
                    state.pinEntered = pinBuffer.length
                } else {
                    state.mode = LockMode.MAIN
                    pendingAction = null
                }
            }
        }
    }

    private fun appendDigit(d: Char) {
        if (verifying) return
        val lockout = settings.pin.remainingLockoutMs()
        if (lockout > 0) {
            state.pinError = true
            main.removeCallbacks(lockoutTicker)
            lockoutTicker.run()
            return
        }
        state.pinError = false
        pinBuffer.append(d)
        state.pinEntered = pinBuffer.length
        if (pinBuffer.length < state.pinLength) return
        val entered = pinBuffer.toString()
        clearPin()
        // הבדיקה ב-FutureUI (חוסמת, אולי מפעילה את התהליך שלו) - לא על ה-main thread
        verifying = true
        val gen = sessionGen
        auth.execute {
            val result = try {
                settings.pin.verify(entered)
            } catch (t: Throwable) {
                Log.w(TAG, "verify failed: ${t.javaClass.simpleName}") // בלי הקוד
                PinStore.Result.Unavailable
            }
            main.post { onVerifyResult(result, gen) }
        }
    }

    private fun onVerifyResult(result: PinStore.Result, gen: Int) {
        verifying = false
        // המסך נכבה / נפתח / התחלף מושב בזמן הבדיקה: התוצאה (גם הצלחה) נזרקת
        if (gen != sessionGen || !locked || suspended) return
        when (result) {
            PinStore.Result.Ok -> {
                settings.onStrongAuth()
                if (faceFailedThisSession) face.learnFromLastProbe()
                state.authenticated = true
                state.mode = LockMode.MAIN
                val action = pendingAction
                pendingAction = null
                if (action != null) action() else unlock()
            }
            PinStore.Result.Wrong -> {
                runCatching { securityLog.onFailedPin() }
                state.pinError = true
                state.pinErrorTick++
                main.removeCallbacks(lockoutTicker)
                lockoutTicker.run()
            }
            PinStore.Result.LockedOut -> {
                state.pinError = true
                main.removeCallbacks(lockoutTicker)
                lockoutTicker.run()
            }
            PinStore.Result.Unavailable -> {
                // לא נספר ככישלון; מנסים להתחבר שוב ל-FutureUI
                state.pinError = true
                state.pinErrorTick++
                state.pinReason = tr("לא ניתן לבדוק את הקוד כרגע - נסה שוב")
                remoteRetry = 0
                refreshRemoteAsync()
            }
        }
    }

    /** חיוג חירום מתוך מסך הקוד: מפעיל את חייגן החירום; החלון יפנה כשהוא בחזית. */
    private fun startEmergencyDialer() {
        try {
            val intent = Intent("com.android.phone.EmergencyDialer.DIAL").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            emergencyUntil = SystemClock.elapsedRealtime() + 15_000
            service.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "emergency dialer failed", e)
            emergencyUntil = 0L
        }
    }

    /** "2 ניסיונות פתיחה שגויים מאז הפעם הקודמת · האחרון היום ב-14:32". */
    private fun showFailedAttemptsNotice(unseen: SecurityLog.Unseen) {
        val countText = if (unseen.count == 1) "ניסיון פתיחה שגוי אחד" else "${unseen.count} ניסיונות פתיחה שגויים"
        val whenText = if (unseen.lastAt > 0) " · האחרון ${formatWhen(unseen.lastAt)}" else ""
        runCatching {
            android.widget.Toast.makeText(service, "$countText מאז הפעם הקודמת$whenText", android.widget.Toast.LENGTH_LONG).show()
        }.onFailure { Log.w(TAG, "failed-attempts notice", it) }
    }

    private fun formatWhen(at: Long): String {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(at))
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).let { it.format(java.util.Date()) == it.format(java.util.Date(at)) }
        return if (today) "היום ב-$time" else "ב-${SimpleDateFormat("d.M", Locale.getDefault()).format(java.util.Date(at))} $time"
    }

    private fun clearPin() {
        // מוחקים את הספרות מהזיכרון, לא רק מאפסים את האורך
        for (i in pinBuffer.indices) pinBuffer.setCharAt(i, '0')
        pinBuffer.setLength(0)
        state.pinEntered = 0
    }

    /** מבצע [action] אחרי זיהוי: מיד אם כבר מזוהה / אין קוד, אחרת אחרי קוד או פנים. */
    private fun requestAuth(action: (() -> Unit)?) {
        if (!state.hasPin || state.authenticated) {
            state.mode = LockMode.MAIN
            if (action != null) action() else unlock()
            return
        }
        pendingAction = action
        state.mode = LockMode.PIN
        if (settings.strongAuthRequired()) state.pinReason = strongAuthReason()
        // OK גם מנסה שוב את הפנים, כמו הרמת הטלפון באייפון
        if (state.faceStatus != FaceStatus.SCANNING) startFaceScan()
    }

    // ------------------------------------------------------------- קיצורים

    private fun useShortcut(id: String) {
        when (id) {
            "none" -> Unit
            // הפנס בלי זיהוי - כמו בכל טלפון
            "flashlight" -> controlManager()?.let { cm ->
                cm.isFlashlightOn = !cm.isFlashlightOn
                cm.toggleFlashlight()
                state.flashlightOn = cm.isFlashlightOn
            }
            else -> requestAuth {
                val pkg = LockCatalog.shortcutPackage(id)
                unlock { if (pkg != null) launchPackage(pkg) }
            }
        }
    }

    private fun launchPackage(pkg: String) {
        try {
            val intent = service.packageManager.getLaunchIntentForPackage(pkg) ?: return
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            service.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch $pkg", e)
        }
    }

    private fun openNotification(key: String, pkg: String) {
        unlock {
            val sbn = NotificationRepository.active.value.firstOrNull { it.key == key }
            val sent = runCatching { sbn?.notification?.contentIntent?.send(); sbn?.notification?.contentIntent != null }.getOrDefault(false)
            if (!sent) launchPackage(pkg)
        }
    }

    // --------------------------------------------------------------- עריכה
    //
    // כמו One UI: המסך נשאר כמו שהוא, כל רכיב במסגרת. חצים בוחרים רכיב, OK
    // פותח את הלוח שלו מלמטה, תפריט = סיום (שמירה), חזור = ביטול. השינויים
    // נראים מיד אבל נשמרים רק בסיום.

    private fun enterEdit() {
        if (!locked) return
        state.mode = LockMode.EDIT
        state.editTarget = EditTarget.CLOCK
        state.editPanel = EditPanel.NONE
        state.focusedNotification = -1
    }

    private fun finishEdit(save: Boolean) {
        if (save) {
            settings.clockStyle = state.clockStyle
            settings.clockColor = state.clockColor
            settings.background = state.background
            settings.widgets = state.widgets
            settings.leftShortcut = state.leftShortcut
            settings.rightShortcut = state.rightShortcut
            if (state.wallpaperId != settings.wallpaperId) {
                // ההגדרה מתעדכנת רק אם הקובץ באמת הוחלף (F36)
                if (LockWallpapers.commit(service, state.wallpaperId)) {
                    settings.wallpaperId = state.wallpaperId
                } else {
                    state.wallpaperId = settings.wallpaperId
                    loadWallpaper()
                }
            } else {
                LockWallpapers.discardPending(service)
            }
        } else {
            LockWallpapers.discardPending(service)
            loadSettings()
            loadWallpaper()
        }
        state.editPanel = EditPanel.NONE
        state.wallpaperLoading = null
        state.mode = LockMode.MAIN
        refreshDynamic()
    }

    private fun onEditKey(code: Int) {
        when (state.editPanel) {
            EditPanel.NONE -> onEditOverviewKey(code)
            EditPanel.CLOCK -> onClockPanelKey(code)
            EditPanel.WIDGETS -> onWidgetsPanelKey(code)
            EditPanel.SHORTCUTS -> onShortcutsPanelKey(code)
            EditPanel.WALLPAPER -> onWallpaperPanelKey(code)
        }
    }

    private fun onEditOverviewKey(code: Int) {
        val t = state.editTarget
        val bottom = t == EditTarget.LEFT_SHORTCUT || t == EditTarget.WALLPAPER || t == EditTarget.RIGHT_SHORTCUT
        when (code) {
            KeyEvent.KEYCODE_DPAD_DOWN -> state.editTarget = when (t) {
                EditTarget.CLOCK -> EditTarget.WIDGETS
                EditTarget.WIDGETS -> EditTarget.WALLPAPER
                else -> t
            }
            KeyEvent.KEYCODE_DPAD_UP -> state.editTarget = when {
                bottom -> EditTarget.WIDGETS
                t == EditTarget.WIDGETS -> EditTarget.CLOCK
                else -> t
            }
            // השורה התחתונה לפי המיקום הפיזי: שמאלה = הקיצור השמאלי
            KeyEvent.KEYCODE_DPAD_LEFT -> if (bottom) state.editTarget =
                if (t == EditTarget.RIGHT_SHORTCUT) EditTarget.WALLPAPER else EditTarget.LEFT_SHORTCUT
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (bottom) state.editTarget =
                if (t == EditTarget.LEFT_SHORTCUT) EditTarget.WALLPAPER else EditTarget.RIGHT_SHORTCUT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> openPanel(t)
            KeyEvent.KEYCODE_BACK -> finishEdit(save = false)
        }
    }

    private fun openPanel(t: EditTarget) {
        state.panelRow = 0
        state.panelIndex = 0
        when (t) {
            EditTarget.CLOCK -> state.editPanel = EditPanel.CLOCK
            EditTarget.WIDGETS -> state.editPanel = EditPanel.WIDGETS
            EditTarget.LEFT_SHORTCUT, EditTarget.RIGHT_SHORTCUT -> {
                state.panelRow = 1
                setShortcutSide(if (t == EditTarget.LEFT_SHORTCUT) 0 else 1)
                state.editPanel = EditPanel.SHORTCUTS
            }
            EditTarget.WALLPAPER -> {
                state.wallpaperCategory = 0
                state.panelRow = 1
                state.editPanel = EditPanel.WALLPAPER
                loadWallpaperCatalog()
            }
        }
    }

    private fun closePanel() {
        state.editPanel = EditPanel.NONE
    }

    /** שעון: שורה 0 סגנון, שורה 1 צבע. RTL - שמאלה = הבא. */
    private fun onClockPanelKey(code: Int) {
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> state.panelRow = 0
            KeyEvent.KEYCODE_DPAD_DOWN -> state.panelRow = 1
            KeyEvent.KEYCODE_DPAD_LEFT -> stepClock(1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> stepClock(-1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> closePanel()
        }
    }

    private fun stepClock(delta: Int) {
        if (state.panelRow == 0) {
            state.clockStyle = (state.clockStyle + delta).coerceIn(0, LockCatalog.clockStyles.lastIndex)
        } else {
            state.clockColor = (state.clockColor + delta).coerceIn(0, LockCatalog.clockColors.lastIndex)
        }
    }

    /** ווידג'טים: רשימה, OK מוסיף/מסיר. הסדר = סדר הבחירה, עד 3. */
    private fun onWidgetsPanelKey(code: Int) {
        val last = LockCatalog.widgetChoices.lastIndex
        when (code) {
            KeyEvent.KEYCODE_DPAD_DOWN -> state.panelIndex = (state.panelIndex + 1).coerceAtMost(last)
            KeyEvent.KEYCODE_DPAD_UP -> state.panelIndex = (state.panelIndex - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> toggleWidget(LockCatalog.widgetChoices[state.panelIndex])
            KeyEvent.KEYCODE_BACK -> closePanel()
        }
    }

    private fun toggleWidget(id: String) {
        val selected = state.widgets.filter { it != "none" }.toMutableList()
        when {
            id in selected -> selected.remove(id)
            selected.size < LockSettings.WIDGET_SLOTS -> selected.add(id)
            else -> return
        }
        state.widgets = List(LockSettings.WIDGET_SLOTS) { selected.getOrNull(it) ?: "none" }
    }

    /** קיצורים: שורה 0 בחירת צד, שורה 1 רשת 3x3. המעבר ברשת בוחר מיד. */
    private fun onShortcutsPanelKey(code: Int) {
        val choices = LockCatalog.shortcutChoices
        val i = state.panelIndex
        if (state.panelRow == 0) {
            when (code) {
                // הלשוניות מסודרות לפי המיקום הפיזי: שמאלית = חזור
                KeyEvent.KEYCODE_DPAD_LEFT -> setShortcutSide(0)
                KeyEvent.KEYCODE_DPAD_RIGHT -> setShortcutSide(1)
                KeyEvent.KEYCODE_DPAD_DOWN -> state.panelRow = 1
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> closePanel()
            }
            return
        }
        val next = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (i % 3 < 2 && i + 1 <= choices.lastIndex) i + 1 else i
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (i % 3 > 0) i - 1 else i
            KeyEvent.KEYCODE_DPAD_DOWN -> if (i + 3 <= choices.lastIndex) i + 3 else i
            KeyEvent.KEYCODE_DPAD_UP -> if (i >= 3) i - 3 else { state.panelRow = 0; i }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> { closePanel(); return }
            else -> return
        }
        if (next != i) {
            state.panelIndex = next
            if (state.shortcutSide == 0) state.leftShortcut = choices[next] else state.rightShortcut = choices[next]
        }
    }

    private fun setShortcutSide(side: Int) {
        state.shortcutSide = side
        val current = if (side == 0) state.leftShortcut else state.rightShortcut
        state.panelIndex = LockCatalog.shortcutChoices.indexOf(current).coerceAtLeast(0)
    }

    /** רקע: שורה 0 קטגוריות, שורה 1 רשת (3 בשורה), שורה 2 טשטוש. */
    private fun onWallpaperPanelKey(code: Int) {
        when (state.panelRow) {
            0 -> when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val delta = if (code == KeyEvent.KEYCODE_DPAD_LEFT) 1 else -1
                    val c = (state.wallpaperCategory + delta).coerceIn(0, state.wallpaperCategories.lastIndex)
                    if (c != state.wallpaperCategory) { state.wallpaperCategory = c; state.panelIndex = 0 }
                }
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> state.panelRow = 1
                KeyEvent.KEYCODE_BACK -> closePanel()
            }
            1 -> {
                val tiles = state.wallpaperTiles
                val i = state.panelIndex.coerceIn(0, tiles.lastIndex)
                when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (i % 3 < 2 && i + 1 <= tiles.lastIndex) state.panelIndex = i + 1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (i % 3 > 0) state.panelIndex = i - 1
                    KeyEvent.KEYCODE_DPAD_DOWN -> when {
                        i + 3 <= tiles.lastIndex -> state.panelIndex = i + 3
                        i / 3 < tiles.lastIndex / 3 -> state.panelIndex = tiles.lastIndex
                        else -> state.panelRow = 2
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> if (i >= 3) state.panelIndex = i - 3 else state.panelRow = 0
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> selectWallpaper(tiles[i])
                    KeyEvent.KEYCODE_BACK -> closePanel()
                }
            }
            else -> when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> state.panelRow = 1
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> state.background = if (state.background == 1) 0 else 1
                KeyEvent.KEYCODE_BACK -> closePanel()
            }
        }
    }

    private fun loadWallpaperCatalog() {
        if (state.wallpaperCatalog.isNotEmpty()) { focusCurrentWallpaper(); return }
        io.execute {
            val list = LockWallpapers.catalog(service)
            main.post {
                state.wallpaperCatalog.clear()
                state.wallpaperCatalog.addAll(list)
                focusCurrentWallpaper()
            }
        }
    }

    private fun focusCurrentWallpaper() {
        val i = state.wallpaperTiles.indexOf(state.wallpaperId)
        if (i >= 0 && state.editPanel == EditPanel.WALLPAPER) state.panelIndex = i
    }

    private fun selectWallpaper(id: String) {
        if (id.isEmpty()) {
            state.wallpaperLoading = null
            state.wallpaperId = ""
            state.wallpaper = state.deviceWallpaper
            return
        }
        if (id == state.wallpaperId || state.wallpaperLoading != null) return
        state.wallpaperLoading = id
        io.execute {
            val bmp = LockWallpapers.fetchPending(service, id)
            main.post {
                if (state.wallpaperLoading != id) return@post
                state.wallpaperLoading = null
                if (bmp != null && state.mode == LockMode.EDIT) {
                    state.wallpaperId = id
                    state.wallpaper = bmp.asImageBitmap()
                }
            }
        }
    }

    // ---------------------------------------------------------- נתונים חיים

    private fun refreshDynamic() {
        try {
            val bm = service.getSystemService(BatteryManager::class.java)
            state.batteryPercent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
            state.charging = bm?.isCharging == true
            val alarm = service.getSystemService(AlarmManager::class.java)?.nextAlarmClock
            state.nextAlarm = alarm?.let { alarmFormat.format(it.triggerTime) }
            state.mediaTitle = runCatching {
                activeMediaControllers().firstOrNull()?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            }.getOrNull()
            state.flashlightOn = controlManager()?.isFlashlightOn == true
            refreshNotifications()
        } catch (e: Exception) {
            Log.w(TAG, "refresh failed", e)
        }
    }

    private fun refreshNotifications() {
        val active = NotificationRepository.active.value
        val pm = service.packageManager
        val visible = active
            .filter { it.packageName != service.packageName && !it.isOngoing && it.notification.safeText("android.title") != null }
            // האפליקציה ביקשה שההתראה לא תופיע במסך נעילה בכלל (VISIBILITY_SECRET) -
            // כמו באנדרואיד, גם כשההגדרה היא "הצג הכל"
            .filter { it.notification.visibility != android.app.Notification.VISIBILITY_SECRET }
        // הספירה בווידג'ט היא של כל ההתראות, לא רק של הארבע שמוצגות (F02)
        state.totalNotifications = visible.size
        val list = visible
            .sortedByDescending { it.postTime }
            .take(MAX_NOTIFICATIONS)
            .map { sbn ->
                val appInfo = runCatching { pm.getApplicationInfo(sbn.packageName, 0) }.getOrNull()
                LockNotification(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    appName = labelCache.getOrPut(sbn.packageName) {
                        appInfo?.let { pm.getApplicationLabel(it).toString() } ?: sbn.packageName
                    },
                    title = sbn.notification.safeText("android.title")?.toString() ?: "",
                    text = sbn.notification.safeText("android.text")?.toString() ?: "",
                    time = sbn.postTime,
                    icon = iconCache.getOrPut(sbn.packageName) {
                        appInfo?.let { runCatching { drawableToBitmap(pm.getApplicationIcon(it), 64).asImageBitmap() }.getOrNull() }
                    },
                )
            }
        // חתימה מלאה ולא רק key: עדכון טקסט של התראה קיימת (אותו key) חייב להתעדכן (F03)
        fun sig(n: LockNotification) = listOf(n.key, n.title, n.text, n.time.toString())
        if (list.map(::sig) != state.notifications.map(::sig)) {
            state.notifications.clear()
            state.notifications.addAll(list)
            if (state.focusedNotification > list.lastIndex) state.focusedNotification = list.lastIndex
        }
    }

    private fun activeMediaControllers(): List<android.media.session.MediaController> = try {
        service.getSystemService(android.media.session.MediaSessionManager::class.java)
            ?.getActiveSessions(android.content.ComponentName(service, FutureNotificationListener::class.java)) ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private val iconCache = HashMap<String, androidx.compose.ui.graphics.ImageBitmap?>()
    private val labelCache = HashMap<String, String>()
    private val alarmFormat = SimpleDateFormat("EEE HH:mm", Locale.forLanguageTag("he"))

    /** מונה שמבטל תוצאת טעינה שהגיעה אחרי שהחלון הוסר / התחילה טעינה חדשה. */
    private var wallpaperGen = 0

    /** פענוח הטפט ב-io ולא על ה-main thread (F08); עד שהוא מוכן הרקע שחור. */
    private fun loadWallpaper() {
        val gen = ++wallpaperGen
        val id = state.wallpaperId
        io.execute {
            val device = runCatching { LockWallpapers.device(service) }.getOrNull()?.asImageBitmap()
            val chosen = if (id.isEmpty()) device
            else runCatching { LockWallpapers.load(service, id) }.getOrNull()?.asImageBitmap()
            main.post {
                if (gen != wallpaperGen) return@post
                state.deviceWallpaper = device
                state.wallpaper = chosen
            }
        }
    }

    private fun drawableToBitmap(d: Drawable, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return bmp
    }

    private fun digitOf(code: Int): Char? = when (code) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (code - KeyEvent.KEYCODE_0)
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (code - KeyEvent.KEYCODE_NUMPAD_0)
        else -> null
    }

    companion object {
        private const val TAG = "LockScreen"
        private const val DIALER_PACKAGE = "com.future.dialer"
        /** ה-Activity היחיד של החייגן; מסך השיחה הוא מסלול בתוכו. */
        private const val DIALER_INCALL_ACTIVITY = "com.future.dialer.MainActivity"
        private const val CLOCK_PACKAGE = "com.future.clock"
        private const val MAX_NOTIFICATIONS = 4
        private val EMERGENCY_PACKAGES = setOf(
            "com.android.phone", "com.android.dialer", "com.android.server.telecom", "com.android.emergency",
            "com.google.android.dialer",
        )

        // StatusBarManager.DISABLE_EXPAND | DISABLE_NOTIFICATION_ALERTS | DISABLE_HOME | DISABLE_RECENT | DISABLE_SEARCH
        private const val DISABLE_FLAGS = 0x00010000 or 0x00040000 or 0x00200000 or 0x01000000 or 0x02000000
        // StatusBarManager.DISABLE2_QUICK_SETTINGS | DISABLE2_NOTIFICATION_SHADE
        private const val DISABLE2_FLAGS = 0x1 or 0x4

        // TYPE_KEYGUARD_DIALOG (אין singleton, מעל הווילון), TYPE_STATUS_BAR_SUB_PANEL, TYPE_NOTIFICATION_SHADE,
        // ובסוף TYPE_APPLICATION_OVERLAY
        private val WINDOW_TYPES = intArrayOf(2009, 2017, 2040, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
    }
}
