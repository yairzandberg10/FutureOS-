package com.future.futureui.statusbar.service

import com.future.sharednav.i18n.tr

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.future.futureui.controlcenter.logic.ControlManager
import com.future.futureui.recents.logic.RecentAppInfo
import com.future.futureui.recents.logic.RecentAppsManager
import com.future.futureui.recents.logic.RecentSnapshots
import com.future.futureui.recents.ui.RecentAppsScreen
import com.future.futureui.statusbar.logic.StatusBarLayoutManager
import com.future.futureui.statusbar.ui.StatusBarScreen
import com.future.futureui.statusbar.ui.VolumeOverlay
import com.future.futureui.theme.ThemeProvider
import com.future.futureui.ui.theme.FutureUITheme
import com.future.futureui.utils.FutureUIActions
import com.future.sharednav.actions.FutureUIActions as SharedActions
import com.future.futureui.utils.FutureUIState

/**
 * שירות "עמוד השדרה" של FutureOS: מציג שורת מצב קבועה (לא רק לפי דרישה, כמו שאר
 * חלקי FutureUI), מיירט את מקשי הווליום ומציג במקומם חלונית ווליום משלנו, ומבקש
 * (דרך root) להסתיר את שורת המצב/ניווט המקורית של אנדרואיד כדי שרק שלנו תוצג.
 */
class StatusBarAccessibilityService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    private lateinit var windowManager: WindowManager
    private var statusBarView: ComposeView? = null
    private var volumeOverlayView: ComposeView? = null
    private var controlManager: ControlManager? = null
    private var layoutManager: StatusBarLayoutManager? = null
    private var threatWatcher: com.future.futureui.security.ThreatWatcher? = null
    private var chatKeeper: ChatKeeper? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val volumeLevelState = mutableFloatStateOf(0.5f)
    private var hideVolumeRunnable: Runnable? = null
    // מצב הכניסה/יציאה של חלון הווליום - היציאה רצה ורק אחריה החלון מוסר
    private val volumeVisible = androidx.compose.animation.core.MutableTransitionState(false)
    private val removeVolumeRunnable = Runnable { removeVolumeOverlayNow() }
    private var statusBarParams: WindowManager.LayoutParams? = null
    private var recentsView: ComposeView? = null
    private var powerMenuView: ComposeView? = null
    private var recentsVisible = false
    private val recentAppsList = androidx.compose.runtime.mutableStateListOf<RecentAppInfo>()
    private val recentAppsManager by lazy { RecentAppsManager(this) }
    private val recentsMemory = mutableStateOf<String?>(null)
    private var recentAppsTriggered = false
    private var lockController: com.future.futureui.lockscreen.LockScreenController? = null
    private val recentAppsRunnable = Runnable {
        recentAppsTriggered = true
        showRecentAppsWithFreshSnapshot()
    }
    private val recentSnapshots by lazy {
        RecentSnapshots(this, StatusBarLayoutManager.heightPx(this), ::isAppOnScreen)
    }

    // גוון שורת המצב: true = לבנה (תוכן שחור), false = שחורה (תוכן לבן). נדגם מהתוכן שמתחתיה.
    private val barLight = mutableStateOf(false)
    // הצבע השולט ברצועה שמתחת לשורה (ARGB), או null כשהיא מעורבת (טפט, תמונה).
    // השורה נצבעת בו מעל אפליקציה, כך שהיא נראית כהמשך של האפליקציה - לבנה מעל
    // לבן, שחורה מעל שחור, ובצבע של האפליקציה מעל כותרת צבעונית.
    private val barColor = mutableStateOf<Int?>(null)
    private val toneExecutor by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }
    private var lastToneShotAt = 0L
    private val toneRunnable = Runnable { sampleBarTone() }
    // דגימה שנייה אחרי שאנימציית המעבר בין החלונות נגמרה - הראשונה מוקדמת כדי
    // שהשורה תחליף גוון מהר, והשנייה מתקנת אם היא תפסה פריים של המעבר.
    private val toneFollowUpRunnable = Runnable { scheduleToneSample(0) }
    // מסך הבית בחזית - השורה שקופה מעל הטפט
    private val onHome = mutableStateOf(false)

    // מתי הדגימה הממתינה תרוץ (uptime), 0 = אין דגימה ממתינה
    private var toneDueAt = 0L

    private fun scheduleToneSample(delayMs: Long) {
        mainHandler.removeCallbacks(toneRunnable)
        toneDueAt = SystemClock.uptimeMillis() + delayMs
        mainHandler.postDelayed(toneRunnable, delayMs)
    }

    /**
     * דגימה אחרי לחיצת מקש: רק כשהמשתמש עוצר ללחוץ, ולא יותר מפעם ב-
     * [KEY_TONE_MIN_GAP_MS] - קודם כל לחיצה צילמה את המסך כולו. מעבר חלון עדיין
     * דוגם מיד (onAccessibilityEvent), וזה לא דוחה דגימה מוקדמת יותר שכבר ממתינה.
     */
    private fun scheduleKeyToneSample() {
        val now = SystemClock.uptimeMillis()
        val delay = com.future.futureui.statusbar.logic.BarTone.keyDrivenDelay(now, lastToneShotAt, KEY_TONE_DEBOUNCE_MS, KEY_TONE_MIN_GAP_MS)
        if (!com.future.futureui.statusbar.logic.BarTone.shouldReplace(now, toneDueAt, now + delay)) return
        scheduleToneSample(delay)
    }

    /**
     * מצלם את המסך ומודד את הבהירות של רצועה בגובה 24dp שמיד מתחת לשורת המצב (השורה
     * עצמה לא נכללת במדידה, כדי שהיא לא תשפיע על עצמה). תוכן בהיר -> שורה לבנה,
     * כהה -> שחורה; בין 0.42 ל-0.58 נשארים בגוון הקיים כדי שלא יהבהב. נשמרת רק
     * הבהירות הממוצעת - הצילום עצמו לא נשמר ולא יוצא מהפונקציה.
     */
    private fun sampleBarTone() {
        toneDueAt = 0L
        val now = SystemClock.uptimeMillis()
        // המערכת מגבילה takeScreenshot (גם צילומי האחרונות והזכוכית משתמשים בו) - מנסים שוב מאוחר יותר.
        if (now - lastToneShotAt < MIN_SHOT_INTERVAL_MS) { scheduleToneSample(MIN_SHOT_INTERVAL_MS - (now - lastToneShotAt) + 10); return }
        lastToneShotAt = now
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, toneExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val sample = runCatching {
                        val buffer = result.hardwareBuffer
                        val hw = android.graphics.Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                        buffer.close()
                        hw?.let { measureStrip(it) }
                    }.onFailure { Log.w("FutureUI", "tone sample failed", it) }.getOrNull()
                    if (sample != null) {
                        mainHandler.post {
                            // הגוון של הטקסט נגזר מהצבע שהשורה תקבל בפועל (אם יש צבע שולט),
                            // אחרת מהבהירות הממוצעת - עם אותו טווח היסטרזיס נגד הבהוב.
                            val luma = sample.dominant?.let { relativeLuma(it) } ?: sample.luma
                            if (luma > 0.58f) barLight.value = true
                            else if (luma < 0.42f) barLight.value = false
                            barColor.value = sample.dominant
                        }
                    }
                }

                override fun onFailure(errorCode: Int) {
                    // חלון מאובטח או הגבלת קצב - נשארים בגוון הקיים ומנסים שוב בקרוב.
                    mainHandler.post { scheduleToneSample(400) }
                }
            })
        } catch (e: Exception) {
            Log.w("FutureUI", "takeScreenshot for tone failed", e)
        }
    }

    private fun relativeLuma(c: Int): Float = com.future.futureui.statusbar.logic.BarTone.relativeLuma(c)

    /**
     * רצועה ברוחב המסך ובגובה 24dp שמיד מתחת לשורה: הבהירות הממוצעת והצבע השולט
     * (ר' BarTone.measure). מהעותק נקראות רק שורות הרצועה, בקריאה אחת ל-getPixels
     * (קודם: getPixel לכל פיקסל). ביטמפ ה-hardware וגם העותק משוחררים מיד.
     *
     * העותק עצמו עדיין של המסך כולו: Bitmap.createBitmap(hw, x, y, w, h) על ביטמפ
     * HARDWARE מעתיק בעצמו את כל המסך לזיכרון ואחר כך מעלה את החיתוך בחזרה ל-GPU,
     * כלומר יקר יותר. במקום זה מצמצמים כמה פעמים הצילום קורה (ר' scheduleKeyToneSample).
     */
    private fun measureStrip(hardware: android.graphics.Bitmap): com.future.futureui.statusbar.logic.BarTone.Sample {
        val density = resources.displayMetrics.density
        val top = (StatusBarLayoutManager.HEIGHT_DP * density).toInt()
        val stripHeight = (24 * density).toInt().coerceAtLeast(1)
        val copy: android.graphics.Bitmap? = runCatching { hardware.copy(android.graphics.Bitmap.Config.ARGB_8888, false) }.getOrNull()
        hardware.recycle()
        val soft = copy ?: return com.future.futureui.statusbar.logic.BarTone.Sample(0f, null)
        try {
            val w = soft.width
            val y0 = top.coerceIn(0, soft.height - 1)
            val rows = (y0 + stripHeight).coerceAtMost(soft.height) - y0
            if (w <= 0 || rows <= 0) return com.future.futureui.statusbar.logic.BarTone.Sample(0f, null)
            val pixels = IntArray(w * rows)
            soft.getPixels(pixels, 0, w, 0, y0, w, rows)
            return com.future.futureui.statusbar.logic.BarTone.measure(pixels, w, rows)
        } finally {
            soft.recycle()
        }
    }

    /** האם אפשר לצלם עכשיו את [pkg]: היא בחזית, רשומה באחרונות, ואין מעליה חלון שלנו. */
    private fun isSnapshotTarget(pkg: String): Boolean =
        FutureUIState.foregroundPackage == pkg && !recentsVisible && powerMenuView == null && recentAppsManager.isTop(pkg) &&
            // צילום נשמר לדיסק ומוצג באחרונות: לא כשהמכשיר נעול, ולא כשהמקלדת
            // פתוחה - סיסמה או קוד שמוקלדים עכשיו היו נכנסים לתמונה.
            !FutureUIState.isLocked && !FutureUIState.isSecured && !isKeyboardShowing() && isAppOnScreen(pkg)

    /**
     * חלון האפליקציה העליון שייך ל-[pkg]. foregroundPackage לבדו לא מספיק: אירוע מאוחר
     * מאפליקציה שכבר ירדה לרקע משנה אותו, ואז צולם מסך אחר תחת השם שלה.
     */
    private fun isAppOnScreen(pkg: String): Boolean = runCatching {
        windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }?.root?.packageName?.toString() == pkg
    }.getOrDefault(false)

    private fun isKeyboardShowing(): Boolean = runCatching {
        windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }.getOrDefault(true)

    // צבע ההדגשה/פוקוס המשותף בין כל אפליקציות FutureOS (ThemeProvider). כאן
    // ניגשים ל-SharedPreferences ישירות במקום דרך ContentResolver כי השירות
    // רץ באותו תהליך/UID בדיוק כמו ה-ContentProvider עצמו (שניהם בתוך FutureUI).
    private val themePrefs by lazy { getSharedPreferences("shared_theme_prefs", Context.MODE_PRIVATE) }
    private val recentsAccentColor = mutableStateOf(Color.White)
    // ערכת הנושא (כהה/בהיר) של המערכת - צבע הרקע האטום של שורת המצב (N-01)
    private val barDarkMode = mutableStateOf(true)
    private val themePrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == ThemeProvider.COL_PRIMARY_COLOR) {
            recentsAccentColor.value = Color(prefs.getInt(ThemeProvider.COL_PRIMARY_COLOR, android.graphics.Color.WHITE))
        }
        if (key == ThemeProvider.COL_IS_DARK_MODE) {
            barDarkMode.value = prefs.getBoolean(ThemeProvider.COL_IS_DARK_MODE, true)
        }
    }

    // המתג "הסתר שורת מצב מקורית" בהגדרות חל מיד (SU-04), לא רק בהפעלה הבאה של השירות
    private val suppressListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "suppress_system_bars") {
            mainHandler.post {
                if (layoutManager?.getSuppressSystemBars() == true) suppressSystemBars() else restoreSystemBars()
            }
        }
    }

    private val bringToFrontReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                FutureUIActions.ACTION_BRING_STATUS_BAR_FRONT -> bringStatusBarToFront()
                // כפתור הכיבוי במרכז הבקרה פותח את אותו תפריט כיבוי אחד.
                ACTION_SHOW_POWER_MENU -> mainHandler.post { showPowerMenu() }
                ACTION_LOCK_NOW -> mainHandler.post { lockController?.lock() }
            }
        }
    }

    // מוגדר ע"י שידורי ACTION_CALL_RINGING/ACTION_CALL_ENDED מ-CallService של dialer -
    // ראו FutureUIActions.ACTION_CALL_RINGING לפירוט. כל עוד שיחה מצלצלת, מקשי
    // CALL/ENDCALL עונים/דוחים אותה מכל מסך, ודאבל-קליק על OK לא פותח את העוזר.
    @Volatile
    private var suppressForActiveCall = false

    private val callReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                FutureUIActions.ACTION_CALL_RINGING -> {
                    suppressForActiveCall = true
                    lockController?.onCallRinging()
                    // מסך השיחה נפתח מכאן, מכל אפליקציה. קודם הוא נפתח רק כש-FutureLauncher
                    // היה בחזית, ודרך שידור לחייגן - שאז ניסה לפתוח Activity מהרקע, ואנדרואיד 12
                    // חסם את זה בשקט. התוצאה: שיחה נכנסת נראתה רק כשפותחים את הטלפון. שירות
                    // נגישות פטור מהחסימה, אז הוא זה שפותח.
                    if (FutureUIState.foregroundPackage != DIALER_PACKAGE) launchCallScreen()
                }
                FutureUIActions.ACTION_CALL_ENDED -> {
                    suppressForActiveCall = false
                    lockController?.onCallEnded()
                }
            }
        }
    }

    private fun launchCallScreen() {
        val launch = packageManager.getLaunchIntentForPackage(DIALER_PACKAGE) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        runCatching { startActivity(launch) }
            .onFailure { Log.w("FutureUI", "could not open the call screen", it) }
    }

    // דאבל-קליק גלובלי על OK (בכל מסך במערכת) פותח את העוזר הקולי. הלחיצה
    // הראשונה תמיד עוברת הלאה מיד בלי לחכות - רק אם מגיעה לחיצה שנייה בתוך
    // החלון נבלע אותה (כדי שהאפליקציה מתחת לא תפעיל את הפעולה שלה פעמיים).
    private val okDoubleClick = com.future.futureui.logic.DoubleClickDetector(DOUBLE_CLICK_WINDOW_MS)

    private val lifecycleRegistry = LifecycleRegistry(this)
    // ה-Recomposer של שורת המצב שייך לשירות ולא לחלון (ר' showStatusBar), כדי
    // שההרכבה תשרוד את הסרת החלון והוספתו מחדש ב-bringStatusBarToFront.
    private val barRecomposeScope = kotlinx.coroutines.CoroutineScope(
        androidx.compose.ui.platform.AndroidUiDispatcher.CurrentThread + kotlinx.coroutines.SupervisorJob()
    )
    private val barRecomposer by lazy {
        androidx.compose.runtime.Recomposer(barRecomposeScope.coroutineContext).also { r ->
            barRecomposeScope.launch { r.runRecomposeAndApplyChanges() }
        }
    }
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    override fun onCreate() {
        super.onCreate()
        try {
            savedStateRegistryController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            controlManager = ControlManager(this)
            layoutManager = StatusBarLayoutManager(this)

            recentsAccentColor.value = Color(themePrefs.getInt(ThemeProvider.COL_PRIMARY_COLOR, android.graphics.Color.WHITE))
            barDarkMode.value = themePrefs.getBoolean(ThemeProvider.COL_IS_DARK_MODE, true)
            themePrefs.registerOnSharedPreferenceChangeListener(themePrefsListener)

            val filter = IntentFilter(FutureUIActions.ACTION_BRING_STATUS_BAR_FRONT).apply {
                addAction(ACTION_SHOW_POWER_MENU)
                addAction(ACTION_LOCK_NOW)
            }
            // שני השידורים נשלחים רק מתוך FutureUI עצמו (מסכי overlay, מרכז הבקרה) -
            // NOT_EXPORTED כדי שאפליקציה זרה לא תוכל להקפיץ את תפריט הכיבוי.
            ContextCompat.registerReceiver(this, bringToFrontReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

            // ACTION_CALL_RINGING/ENDED מגיעים משידור מפורש (setPackage) של dialer.
            // השולח חייב להחזיק את הרשאת המערכת - אחרת כל אפליקציה יכלה לזייף "שיחה
            // מצלצלת" ולנטרל את הדאבל-קליק על OK / לפתוח את מסך השיחה.
            val callFilter = IntentFilter().apply {
                addAction(FutureUIActions.ACTION_CALL_RINGING)
                addAction(FutureUIActions.ACTION_CALL_ENDED)
            }
            ContextCompat.registerReceiver(
                this, callReceiver, callFilter, SharedActions.PERMISSION_SYSTEM, null, ContextCompat.RECEIVER_EXPORTED
            )

            // הגנה בזמן אמת מפני השתלטות של אפליקציות זרות (שירות נגישות, מנהל מכשיר וכו')
            threatWatcher = runCatching {
                com.future.futureui.security.ThreatWatcher(this).also { it.start() }
            }.onFailure { Log.w("FutureUI", "threat watcher failed", it) }.getOrNull()
        } catch (e: Exception) {
            Log.e("FutureUI", "Error in StatusBar onCreate", e)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        // השירות הזה מורשה לצלם מסך - ההתראה הצפה משתמשת בו לרקע הזכוכית
        com.future.futureui.utils.FrostedBackdrop.service = this
        if (layoutManager?.getSuppressSystemBars() == true) {
            suppressSystemBars()
        }
        layoutManager?.registerListener(suppressListener)
        showStatusBar()
        scheduleToneSample(150)
        exemptCallAppsFromBackgroundRestriction()
        ensureSiblingServicesEnabled()
        if (chatKeeper == null) chatKeeper = ChatKeeper(this).also { it.start() }
        runCatching { com.future.futureui.security.ClosedPhoneLock.apply(this) }
        if (lockController == null) {
            lockController = com.future.futureui.lockscreen.LockScreenController(
                service = this,
                owner = this,
                windowManager = windowManager,
                controlManager = { controlManager },
                accentColor = { recentsAccentColor.value },
                bringStatusBarFront = { bringStatusBarToFront() },
            ).also { it.start() }
        }
    }

    /**
     * מנהל הסוללה של היצרן מסמן כמעט כל אפליקציה כ"מוגבלת ברקע" (RUN_ANY_IN_BACKGROUND
     * ignore). על החייגן זה קטלני: כשהתהליך שלו לא רץ, Telecom לא מצליח להעיר את
     * ה-InCallService בשיחה נכנסת - אין מסך, אין באנר, והשיחה נראית רק מתוך החייגן.
     * כאן (שרץ תמיד) מחזירים את ההיתר בכל הפעלה, כי היצרן עלול להחיל את ההגבלה מחדש.
     */
    private fun exemptCallAppsFromBackgroundRestriction() {
        val packages = listOf("com.future.dialer", "com.future.messages", "com.future.clock", packageName)
        controlManager?.runRootCommandAsync(
            packages.joinToString("; ") { "cmd appops set $it RUN_ANY_IN_BACKGROUND allow; dumpsys deviceidle whitelist +$it" } +
                // אנדרואיד 12 חוסם פתיחת Activity מהרקע, גם מ-InCallService (במכשיר נמצאה דחייה
                // של SYSTEM_ALERT_WINDOW לחייגן). עם ההיתר הזה מסך השיחה הנכנסת נפתח מכל מקום.
                "; cmd appops set com.future.dialer SYSTEM_ALERT_WINDOW allow" +
                // אותה חסימה הסתירה את מסך הצלצול של השעון כשהמסך דלוק.
                "; cmd appops set com.future.clock SYSTEM_ALERT_WINDOW allow"
        )
    }

    /**
     * מרכז הבקרה (* ארוכה) ומרכז ההתראות (# ארוכה) הם שירותי נגישות נפרדים, ואנדרואיד
     * מכבה שירות נגישות בשקט אחרי קריסה, עדכון או איפוס של היצרן. במכשיר נמצא שורת
     * המצב פעילה ומרכז הבקרה כבוי - ולכן "אי אפשר לפתוח את מרכז הבקרה", בלי שום הודעה.
     * השירות הזה רץ תמיד, אז בכל הפעלה הוא מחזיר את שני האחים לרשימה (root, כמו
     * שאר פעולות המערכת כאן). במצב SystemUI (FutureSystemUI) השירות הזה כבוי בעצמו
     * (HandoverFeature), כך שאין כאן התנגשות איתו.
     */
    private fun ensureSiblingServicesEnabled() {
        val key = android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        val current = runCatching { android.provider.Settings.Secure.getString(contentResolver, key) }.getOrNull().orEmpty()
        val parts = current.split(':').filter { it.isNotBlank() }
        val enabled = parts.mapNotNull { android.content.ComponentName.unflattenFromString(it) }.toSet()
        val missing = listOf(
            com.future.futureui.controlcenter.service.ControlCenterAccessibilityService::class.java,
            com.future.futureui.notificationcenter.service.NotificationCenterAccessibilityService::class.java,
        ).map { android.content.ComponentName(this, it) }.filter { it !in enabled }
        if (missing.isEmpty()) return
        val next = (parts + missing.map { it.flattenToShortString() }).joinToString(":")
        Log.i("FutureUI", "re-enabling accessibility services: ${missing.joinToString { it.shortClassName }}")
        controlManager?.runRootCommandAsync(
            "settings put secure enabled_accessibility_services " + com.future.sharednav.root.RootShell.quote(next) + "; settings put secure accessibility_enabled 1"
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            pkg?.let { FutureUIState.foregroundPackage = it }
            // "אחרונות" = רק אפליקציות שהמשתמש באמת פתח (ר' RecentAppsManager.record).
            runCatching { recentAppsManager.record(pkg, event.className?.toString()) }
            // צילום המסך לכרטיס שלה באחרונות - אחרי שהחלון סיים להיפתח
            if (pkg != null && recentAppsManager.isTop(pkg)) recentSnapshots.schedule(pkg, 900, ::isSnapshotTarget)
            if (pkg == "android" || pkg == "com.android.systemui") {
                // חלון מערכת: נותנים לו לסיים לעלות. BACK שנשלח מוקדם מדי היה מגיע לאפליקציה
                // שמתחת, והטקסטים שמזהים את תפריט הכיבוי עוד לא היו מוכנים.
                val copy = AccessibilityEvent.obtain(event)
                mainHandler.postDelayed({ maybeReplaceSystemPowerMenu(pkg, copy.className?.toString(), copy) }, SYSTEM_WINDOW_SETTLE_MS)
            }
            lockController?.onForegroundChanged(pkg, event.className?.toString())
            if (pkg != null && pkg != packageName) onHome.value = pkg == HOME_PACKAGE
            // הגוון נדגם מיד כשהחלון החדש התחיל להצטייר, ושוב אחרי שהמעבר נגמר.
            // 40ms ולא 120ms: השורה מחליפה צבע כמעט יחד עם האפליקציה (צילום מסך
            // לוקח עוד כ-30ms). הדגימה השנייה מתקנת אם הראשונה תפסה פריים של המעבר.
            scheduleToneSample(TONE_FIRST_SAMPLE_MS)
            mainHandler.removeCallbacks(toneFollowUpRunnable)
            TONE_FOLLOW_UPS_MS.forEach { mainHandler.postDelayed(toneFollowUpRunnable, it) }
        }
    }
    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        // מקש לא מצלם את המסך מיד: הגוון נדגם רק כשהמשתמש עוצר ולכל היותר פעם
        // בשנייה וחצי (מעבר חלון דוגם מיד, ב-onAccessibilityEvent).
        if (event.action == KeyEvent.ACTION_UP) scheduleKeyToneSample()
        // כשהמשתמש מפסיק ללחוץ - מצלמים שוב, כדי שכרטיס האחרונות יראה איפה עזבנו.
        // לכל היותר פעם ב-10 שניות לאותה אפליקציה (הצילום נדחה, לא מבוטל), ופתיחת
        // האחרונות ממילא מצלמת מחדש את האפליקציה שבחזית.
        if (event.action == KeyEvent.ACTION_UP && !recentsVisible) {
            val fg = FutureUIState.foregroundPackage
            if (fg != null && recentAppsManager.isTop(fg)) {
                recentSnapshots.scheduleThrottled(fg, KEY_SNAPSHOT_DEBOUNCE_MS, KEY_SNAPSHOT_MIN_GAP_MS, ::isSnapshotTarget)
            }
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                adjustVolume(if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1)
            }
            // צורכים תמיד את אירוע המקש כדי שחלונית הווליום המקורית של אנדרואיד לא תופיע
            return true
        }

        // תפריט הכיבוי (החזקת מקש ההפעלה): BACK סוגר, השאר עוברים לחלון שלו.
        if (powerMenuView != null) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) hidePowerMenu()
                return true
            }
            return false
        }

        // מסך הנעילה תופס את כל שאר המקשים (ר' LockScreenController.onKey)
        if (lockController?.onKey(event) == true) return true

        // כשמסך "אפליקציות אחרונות" שלנו גלוי, BACK סוגר אותו וכל שאר המקשים
        // (חצים, אישור, Menu לסגירת פריט) עוברים ישירות לחלון שלו כדי שהניווט
        // בפוקוס יעבוד רגיל.
        if (recentsVisible) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) hideRecentApps()
                return true
            }
            return false
        }

        // לחיצה ארוכה על מקש Options/Menu פותחת "אפליקציות אחרונות" מכל מקום
        // בטלפון. לחיצה קצרה (משוחררת לפני שהריצה הארוכה הספיקה לרוץ) לא עושה כלום
        // בעצמה - במקום זאת משודרת ב-ACTION_OPTIONS_SHORT_PRESS כדי שהאפליקציה
        // שבחזית תוכל להגיב (למשל לפתוח תפריט משלה), כי המקש עצמו תמיד נחסם
        // כאן ולא יכול להגיע לאף אפליקציה בשום צורה אחרת.
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) {
                    recentAppsTriggered = false
                    mainHandler.removeCallbacks(recentAppsRunnable)
                    mainHandler.postDelayed(recentAppsRunnable, 600)
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                mainHandler.removeCallbacks(recentAppsRunnable)
                if (!recentAppsTriggered) {
                    sendOptionsShortPressBroadcast()
                }
            }
            return true
        }

        // מקשי CALL/ENDCALL הפיזיים חייבים לענות/לדחות שיחה מצלצלת גם כשה-dialer אינו
        // בחזית. לא נצרכים, כדי לא לשבור את הטיפול הישיר ב-dialer כשהוא כן בחזית -
        // answer/reject אידמפוטנטיים.
        if (suppressForActiveCall && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_CALL -> sendBroadcast(Intent(FutureUIActions.ACTION_ANSWER_CALL).setPackage(DIALER_PACKAGE))
                KeyEvent.KEYCODE_ENDCALL -> sendBroadcast(Intent(FutureUIActions.ACTION_REJECT_CALL).setPackage(DIALER_PACKAGE))
            }
        }

        val isOkKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
        if (isOkKey && !suppressForActiveCall) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                if (okDoubleClick.onDown(SystemClock.elapsedRealtime())) {
                    launchVoiceAssistant()
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP && okDoubleClick.onUp()) {
                return true
            }
        }

        return super.onKeyEvent(event)
    }

    private fun launchVoiceAssistant() {
        // נעול (גם כשמסך הנעילה פינה מקום לשיחה/מעורר): לא פותחים אפליקציה מעליו
        if (FutureUIState.isSecured) return
        try {
            val intent = packageManager.getLaunchIntentForPackage(VOICE_ASSISTANT_PACKAGE) ?: return
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            Log.e("FutureUI", "Failed to launch voice assistant", e)
        }
    }

    /** לחיצה קצרה על Options/Menu - לא סקופ לחבילה שלנו בכוונה (בניגוד ל-
     * bringFrontIntent), כדי שכל אפליקציה בחזית תוכל להאזין ולהגיב. */
    private fun sendOptionsShortPressBroadcast() {
        try {
            sendBroadcast(Intent(FutureUIActions.ACTION_OPTIONS_SHORT_PRESS), FutureUIActions.PERMISSION_SYSTEM)
        } catch (e: Exception) {
            Log.e("FutureUI", "Error sending options short-press broadcast", e)
        }
    }

    private fun adjustVolume(direction: Int) {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            // הזרם לפי המצב: בשיחה - עוצמת השיחה, בצלצול - הצלצול, אחרת מוזיקה (SU-03)
            val stream = when (audio.mode) {
                AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> AudioManager.STREAM_VOICE_CALL
                AudioManager.MODE_RINGTONE -> AudioManager.STREAM_RING
                else -> AudioManager.STREAM_MUSIC
            }
            val max = audio.getStreamMaxVolume(stream)
            val min = audio.getStreamMinVolume(stream)
            val current = audio.getStreamVolume(stream)
            val next = (current + direction).coerceIn(min, max)
            audio.setStreamVolume(stream, next, 0)
            val fraction = if (max > 0) next.toFloat() / max else 0f
            volumeLevelState.floatValue = fraction
            showVolumeOverlay()
        } catch (e: Exception) {
            Log.e("FutureUI", "Error adjusting volume", e)
        }
    }

    private fun showStatusBar() {
        if (statusBarView != null) return
        try {
            // גובה החלון מכסה לפחות את שורת המערכת (48px במכשיר) ולא רק 28dp
            val heightPx = StatusBarLayoutManager.heightPx(this)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                heightPx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP
            }
            statusBarParams = params

            statusBarView = ComposeView(this).apply {
                // ההרכבה חיה כל עוד השירות חי, ולא נהרסת כשהחלון יורד מה-WindowManager.
                // bringStatusBarToFront מסיר ומוסיף את החלון בכל פתיחה של מרכז הבקרה,
                // מרכז ההתראות או מסך הנעילה; עם ברירת המחדל (dispose on detach) השורה
                // נבנתה שם מאפס - כל המאזינים, ה-TelephonyCallback והאייקונים נרשמו מחדש.
                // Recomposer משלנו: זה של החלון מבוטל ברגע שהחלון יורד, ואיתו ההרכבה.
                setParentCompositionContext(barRecomposer)
                setViewCompositionStrategy(
                    androidx.compose.ui.platform.ViewCompositionStrategy
                        .DisposeOnLifecycleDestroyed(this@StatusBarAccessibilityService)
                )
                setViewTreeLifecycleOwner(this@StatusBarAccessibilityService)
                setViewTreeSavedStateRegistryOwner(this@StatusBarAccessibilityService)
                setViewTreeViewModelStoreOwner(this@StatusBarAccessibilityService)
                setContent {
                    FutureUITheme {
                        StatusBarScreen(
                            modifier = Modifier.fillMaxSize(),
                            controlManager = controlManager,
                            layoutManager = layoutManager,
                            accentColor = recentsAccentColor.value,
                            lightTone = barLight.value,
                            sampledColor = barColor.value?.let { androidx.compose.ui.graphics.Color(it) },
                            onHome = onHome.value,
                        )
                    }
                }
            }

            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            windowManager.addView(statusBarView, params)
        } catch (e: Exception) {
            Log.e("FutureUI", "Error showing status bar", e)
        }
    }

    /**
     * חלונות overlay חדשים (מרכז בקרה, מרכז התראות, מסך נעילה) נוספים מעל שורת
     * המצב שלנו כי הם נוצרים אחריה. מסירים ומוסיפים מחדש את חלון שורת המצב כדי
     * שהיא תישאר תמיד העליונה ביותר, ממש כמו שורת מצב אמיתית.
     */
    private fun bringStatusBarToFront() {
        val view = statusBarView ?: return
        val params = statusBarParams ?: return
        try {
            windowManager.removeView(view)
            windowManager.addView(view, params)
        } catch (e: Exception) {
            Log.e("FutureUI", "Error bringing status bar to front", e)
        }
    }

    private fun showVolumeOverlay() {
        hideVolumeRunnable?.let { mainHandler.removeCallbacks(it) }
        mainHandler.removeCallbacks(removeVolumeRunnable)
        volumeVisible.targetState = true

        if (volumeOverlayView == null) {
            try {
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP
                }

                volumeOverlayView = ComposeView(this).apply {
                    setViewTreeLifecycleOwner(this@StatusBarAccessibilityService)
                    setViewTreeSavedStateRegistryOwner(this@StatusBarAccessibilityService)
                    setViewTreeViewModelStoreOwner(this@StatusBarAccessibilityService)
                    setContent {
                        FutureUITheme {
                            VolumeOverlay(
                                level = volumeLevelState.floatValue,
                                modifier = Modifier.fillMaxWidth(),
                                visibleState = volumeVisible,
                            )
                        }
                    }
                }
                windowManager.addView(volumeOverlayView, params)
            } catch (e: Exception) {
                Log.e("FutureUI", "Error showing volume overlay", e)
                // בלי איפוס השדה הקריאה הבאה חושבת שהחלון קיים ולא מנסה שוב
                volumeOverlayView = null
            }
        }

        hideVolumeRunnable = Runnable { hideVolumeOverlay() }
        mainHandler.postDelayed(hideVolumeRunnable!!, 1500)
    }

    /** מתחיל את היציאה; החלון מוסר אחריה. */
    private fun hideVolumeOverlay() {
        if (volumeOverlayView == null) return
        volumeVisible.targetState = false
        mainHandler.removeCallbacks(removeVolumeRunnable)
        mainHandler.postDelayed(removeVolumeRunnable, 260)
    }

    private fun removeVolumeOverlayNow() {
        mainHandler.removeCallbacks(removeVolumeRunnable)
        try {
            volumeOverlayView?.let { windowManager.removeView(it) }
        } catch (e: Exception) {
            Log.e("FutureUI", "Error hiding volume overlay", e)
        }
        volumeOverlayView = null
    }

    /**
     * החזקת מקש ההפעלה פותחת את חלון הכיבוי של אנדרואיד (GlobalActionsDialog
     * של com.android.systemui) - מקש ההפעלה עצמו לא מגיע לשירותי נגישות, אז
     * מזהים את החלון כשהוא עולה, סוגרים אותו ב-BACK ופותחים את שלנו במקומו.
     */
    private fun maybeReplaceSystemPowerMenu(pkg: String?, cls: String?, event: AccessibilityEvent) {
        // ב-ROM של Duoqin התפריט הוא AlertDialog כללי של system_server (חבילה
        // "android") - לא GlobalActionsDialog של com.android.systemui. שם המחלקה
        // לא מבדיל אותו מדיאלוגים אחרים של המערכת, אז בודקים את הטקסט שבו.
        if (pkg != "android" && pkg != "com.android.systemui") return
        if (cls == null) return
        val byClass = POWER_MENU_CLASS_HINTS.any { cls.contains(it, ignoreCase = true) }
        val texts = if (byClass) emptyList() else windowTexts(event)
        // בלי הטקסטים עצמם: חלון מערכת יכול להציג תוכן פרטי (שם, מספר, הודעה).
        // Log.d ולא i: R8 מסיר רק d/v ב-release, וחלון מערכת יכול להכיל תוכן פרטי (SU-25)
        Log.d("FutureUI", "system window: $pkg / $cls / ${texts.size} texts")
        val byText = texts.count { t -> POWER_MENU_LABELS.any { t.equals(it, ignoreCase = true) } } >= 1 &&
            texts.any { t -> POWER_OFF_LABELS.any { t.equals(it, ignoreCase = true) } }
        if (!byClass && !byText) return
        performGlobalAction(GLOBAL_ACTION_BACK)
        // גיבוי: אם BACK לא סגר, root סוגר דיאלוגי מערכת.
        controlManager?.runRootCommandAsync("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        mainHandler.postDelayed({ showPowerMenu() }, 150)
    }

    /** כל הטקסטים בחלון שעלה (טקסט האירוע + עץ הצמתים, עד עומק מוגבל). */
    private fun windowTexts(event: AccessibilityEvent): List<String> {
        val out = ArrayList<String>()
        event.text?.forEach { t -> t?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add) }
        val root = runCatching { event.source ?: rootInActiveWindow }.getOrNull() ?: return out
        fun walk(node: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 12 || out.size > 40) return
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
            for (i in 0 until node.childCount) walk(runCatching { node.getChild(i) }.getOrNull(), depth + 1)
        }
        runCatching { walk(root, 0) }
        return out
    }

    private val powerAirplaneState = mutableStateOf(false)
    private val powerSilentState = mutableStateOf(false)

    private fun showPowerMenu() {
        if (powerMenuView != null) return
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            powerAirplaneState.value = android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 0
            powerSilentState.value = audio?.ringerMode == AudioManager.RINGER_MODE_SILENT

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            )
            powerMenuView = ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@StatusBarAccessibilityService)
                setViewTreeSavedStateRegistryOwner(this@StatusBarAccessibilityService)
                setViewTreeViewModelStoreOwner(this@StatusBarAccessibilityService)
                setContent {
                    FutureUITheme {
                        com.future.futureui.controlcenter.ui.PowerMenuScreen(
                            onPowerOff = {
                                hidePowerMenu()
                                android.widget.Toast.makeText(this@StatusBarAccessibilityService, tr("מכבה את המכשיר..."), android.widget.Toast.LENGTH_SHORT).show()
                                controlManager?.runRootCommandAsync("reboot -p")
                            },
                            onRestart = {
                                hidePowerMenu()
                                android.widget.Toast.makeText(this@StatusBarAccessibilityService, tr("מפעיל מחדש..."), android.widget.Toast.LENGTH_SHORT).show()
                                controlManager?.runRootCommandAsync("reboot")
                            },
                            onCancel = { hidePowerMenu() },
                            airplaneOn = powerAirplaneState.value,
                            onAirplane = onAirplane@{
                                // מצב טיסה מהמכשיר נעול = גנב מנתק אותו מהרשת ומאיתור. כמו
                                // "נעילת רשת ואבטחה" בסמסונג: רק אחרי פתיחה.
                                if (FutureUIState.isSecured) {
                                    android.widget.Toast.makeText(this@StatusBarAccessibilityService, "צריך לפתוח את הנעילה קודם", android.widget.Toast.LENGTH_SHORT).show()
                                    return@onAirplane
                                }
                                val next = !powerAirplaneState.value
                                powerAirplaneState.value = next
                                controlManager?.let { cm ->
                                    cm.isAirplaneOn = next
                                    cm.toggleAirplane()
                                }
                            },
                            silentOn = powerSilentState.value,
                            onSilent = {
                                val next = !powerSilentState.value
                                val mode = if (next) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
                                val ok = runCatching { audio?.ringerMode = mode }.isSuccess
                                if (ok) {
                                    powerSilentState.value = next
                                } else {
                                    controlManager?.runRootCommandAsync("cmd notification allow_dnd $packageName")
                                }
                            },
                            onScreenshot = {
                                hidePowerMenu()
                                // אחרי שהתפריט ירד מהמסך - אחרת הוא ייכנס לצילום.
                                mainHandler.postDelayed({
                                    controlManager?.runRootCommandAsync(
                                        "d=/sdcard/Pictures/Screenshots; mkdir -p \$d; " +
                                            "f=\$d/Screenshot_\$(date +%Y%m%d-%H%M%S).png; screencap -p \$f; " +
                                            "am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://\$f"
                                    )
                                }, 600)
                            },
                        )
                    }
                }
            }
            windowManager.addView(powerMenuView, params)
            FutureUIState.powerMenuOpen.value = true
        } catch (e: Exception) {
            Log.e("FutureUI", "Error showing power menu", e)
            powerMenuView = null
        }
    }

    private fun hidePowerMenu() {
        try {
            powerMenuView?.let { windowManager.removeView(it) }
        } catch (e: Exception) {
            Log.e("FutureUI", "Error hiding power menu", e)
        }
        powerMenuView = null
        FutureUIState.powerMenuOpen.value = false
    }

    /**
     * מצלם קודם את האפליקציה שבחזית ורק אז פותח את מסך האחרונות - אחרת הצילום
     * (שמתבצע באיחור קל בצד המערכת) עלול לתפוס את מסך האחרונות עצמו.
     */
    private fun showRecentAppsWithFreshSnapshot() {
        val fg = FutureUIState.foregroundPackage
        if (fg == null || !isSnapshotTarget(fg)) { showRecentApps(); return }
        recentSnapshots.cancelPending()
        var shown = false
        val show = { if (!shown) { shown = true; showRecentApps() } }
        mainHandler.postDelayed({ show() }, 600)
        recentSnapshots.capture(fg) { show() }
    }

    /** מסך "אפליקציות אחרונות" עצמאי מבוסס UsageStatsManager, במקום GLOBAL_ACTION_RECENTS המכוער. */
    private fun showRecentApps() {
        if (recentsVisible) return
        // נעול (גם כשמסך הנעילה פינה מקום לשיחה): האחרונות מציגות צילומים של כל האפליקציות
        if (FutureUIState.isSecured) return
        try {
            if (!recentAppsManager.hasUsageAccess()) {
                controlManager?.runRootCommandAsync("appops set $packageName GET_USAGE_STATS allow")
            }
            recentAppsList.clear()
            recentAppsList.addAll(recentAppsManager.getRecentApps())
            recentsMemory.value = recentAppsManager.memorySummary()

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            )

            recentsView = ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@StatusBarAccessibilityService)
                setViewTreeSavedStateRegistryOwner(this@StatusBarAccessibilityService)
                setViewTreeViewModelStoreOwner(this@StatusBarAccessibilityService)
                setContent {
                    FutureUITheme {
                        RecentAppsScreen(
                            apps = recentAppsList,
                            snapshots = recentSnapshots.images,
                            accentColor = recentsAccentColor.value,
                            onLaunch = { app ->
                                try {
                                    val intent = packageManager.getLaunchIntentForPackage(app.packageName)
                                    intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    if (intent != null) startActivity(intent)
                                } catch (e: Exception) {
                                    Log.e("FutureUI", "Error launching recent app", e)
                                }
                                hideRecentApps()
                            },
                            onClose = { app ->
                                com.future.sharednav.root.AppCloser.command(this@StatusBarAccessibilityService, app.packageName)
                                    ?.let { controlManager?.runRootCommandAsync(it) }
                                recentAppsManager.remove(app.packageName)
                                recentSnapshots.remove(app.packageName)
                                recentAppsList.remove(app)
                            },
                            onCloseAll = {
                                val all = recentAppsList.toList()
                                if (all.isNotEmpty()) {
                                    controlManager?.runRootCommandAsync(
                                        all.mapNotNull { com.future.sharednav.root.AppCloser.command(this@StatusBarAccessibilityService, it.packageName) }
                                            .joinToString("; ")
                                    )
                                }
                                recentAppsManager.clear()
                                recentSnapshots.clear()
                                recentAppsList.clear()
                                hideRecentApps()
                            },
                            memorySummary = recentsMemory.value,
                            onDismiss = { hideRecentApps() }
                        )
                    }
                }
            }

            windowManager.addView(recentsView, params)
            recentsVisible = true
            FutureUIState.recentsOpen.value = true

            val bringFrontIntent = Intent(FutureUIActions.ACTION_BRING_STATUS_BAR_FRONT)
            bringFrontIntent.setPackage(packageName)
            sendBroadcast(bringFrontIntent)
        } catch (e: Exception) {
            Log.e("FutureUI", "Error showing recent apps", e)
        }
    }

    private fun hideRecentApps() {
        try {
            recentsView?.let { windowManager.removeView(it) }
        } catch (e: Exception) {
            Log.e("FutureUI", "Error hiding recent apps", e)
        }
        recentsView = null
        recentsVisible = false
        FutureUIState.recentsOpen.value = false
    }

    /**
     * מבקש מהמערכת (דרך root) להיכנס למצב אימרסיבי מלא כברירת מחדל, כדי שהשורה
     * המקורית של אנדרואיד לא תוצג מתחת לשלנו. לא נבדק על מכשיר אמיתי - כדאי
     * לוודא שהפקודה עובדת על ה-ROM הספציפי (יאיר: תבדוק על המכשיר בפועל).
     */
    private fun suppressSystemBars() {
        val ours = "immersive.full=*"
        // שומרים את הערך הקודם פעם אחת בלבד (לא דורסים אותו בהפעלה חוזרת)
        layoutManager?.let { lm ->
            if (!lm.hasSavedPolicyControl()) {
                val current = runCatching { android.provider.Settings.Global.getString(contentResolver, "policy_control") }.getOrNull()
                lm.savePolicyControl(current?.takeIf { it != ours })
            }
        }
        controlManager?.runRootCommandAsync("settings put global policy_control ${com.future.sharednav.root.RootShell.quote(ours)}")
    }

    /** מחזיר את policy_control למה שהיה לפני שלנו; אם לא שינינו - לא נוגעים. */
    private fun restoreSystemBars() {
        val lm = layoutManager ?: return
        if (!lm.hasSavedPolicyControl()) return
        val prev = lm.getSavedPolicyControl()
        controlManager?.runRootCommandAsync(
            if (prev.isEmpty()) "settings delete global policy_control"
            else "settings put global policy_control ${com.future.sharednav.root.RootShell.quote(prev)}"
        )
        lm.clearSavedPolicyControl()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        // השירות הופסק (המשתמש כיבה את הנגישות): שורת המערכת חוזרת
        restoreSystemBars()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(toneRunnable)
        mainHandler.removeCallbacks(toneFollowUpRunnable)
        if (com.future.futureui.utils.FrostedBackdrop.service === this) com.future.futureui.utils.FrostedBackdrop.service = null
        try {
            removeVolumeOverlayNow()
            hideRecentApps()
            hidePowerMenu()
            lockController?.dispose()
            lockController = null
            recentSnapshots.dispose()
            statusBarView?.let {
                windowManager.removeView(it)
                it.disposeComposition()
            }
            statusBarView = null
        } catch (e: Exception) {
            Log.e("FutureUI", "Error tearing down status bar", e)
        }
        restoreSystemBars()
        controlManager?.dispose()
        runCatching { threatWatcher?.stop() }
        threatWatcher = null
        chatKeeper?.stop()
        chatKeeper = null
        try {
            unregisterReceiver(bringToFrontReceiver)
            unregisterReceiver(callReceiver)
        } catch (e: Exception) {
            android.util.Log.w("StatusBarAccessibilityS", "onDestroy failed", e)
        }
        layoutManager?.unregisterListener(suppressListener)
        try {
            themePrefs.unregisterOnSharedPreferenceChangeListener(themePrefsListener)
        } catch (e: Exception) {
            android.util.Log.w("StatusBarAccessibilityS", "onDestroy failed", e)
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        barRecomposer.cancel()
        barRecomposeScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        store.clear()
        super.onDestroy()
    }

    companion object {
        private const val VOICE_ASSISTANT_PACKAGE = "com.future.assistant"
        private const val DIALER_PACKAGE = "com.future.dialer"
        private const val HOME_PACKAGE = "com.future.futurelauncher"
        private const val DOUBLE_CLICK_WINDOW_MS = 300L
        /** Android 12 מתיר צילום מסך אחד לשירות נגישות כל 333ms. */
        private const val MIN_SHOT_INTERVAL_MS = 340L
        /** הדגימה הראשונה אחרי מעבר חלון. */
        private const val TONE_FIRST_SAMPLE_MS = 40L
        /** הדגימות הנוספות: אחרי אנימציית המעבר (200ms + קפיץ), ושוב למקרה שהאפליקציה עוד
         *  לא ציירה את עצמה. בהפעלה קרה מוצג קודם חלון פתיחה לבן, ובלי הדגימות המאוחרות
         *  השורה נשארה לבנה מעל אפליקציה כהה עד לחיצת מקש. כל אחת לפחות
         *  MIN_SHOT_INTERVAL_MS אחרי הקודמת. */
        private val TONE_FOLLOW_UPS_MS = longArrayOf(400L, 1200L, 3000L, 6000L)
        /** דגימת גוון אחרי מקש: מחכים שהמשתמש יעצור... */
        private const val KEY_TONE_DEBOUNCE_MS = 350L
        /** ...ולא יותר מפעם כזו בכל פרק הזמן הזה. */
        private const val KEY_TONE_MIN_GAP_MS = 1500L
        /** צילום לכרטיס האחרונות אחרי שהמשתמש הפסיק ללחוץ. */
        private const val KEY_SNAPSHOT_DEBOUNCE_MS = 1500L
        /** לכל היותר צילום כזה אחד לאפליקציה בכל פרק הזמן הזה. */
        private const val KEY_SNAPSHOT_MIN_GAP_MS = 10_000L
        private const val SYSTEM_WINDOW_SETTLE_MS = 300L
        const val ACTION_SHOW_POWER_MENU = "com.future.futureui.ACTION_SHOW_POWER_MENU"
        const val ACTION_LOCK_NOW = "com.future.futureui.ACTION_LOCK_NOW"
        private val POWER_MENU_CLASS_HINTS = listOf("globalactions", "ActionsDialog", "PowerMenu", "ShutdownDialog")
        /** השורות של תפריט הכיבוי של אנדרואיד, עברית ואנגלית. */
        private val POWER_OFF_LABELS = listOf(tr("כיבוי"), tr("כבה"), "Power off", "Shut down", "Shutdown")
        private val POWER_MENU_LABELS = POWER_OFF_LABELS + listOf(tr("הפעלה מחדש"), tr("אתחול"), "Restart", "Reboot", tr("מצב טיסה"), "Airplane mode")
    }
}
