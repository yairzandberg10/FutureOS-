package com.future.futurelauncher

import com.future.sharednav.i18n.tr

import com.future.sharednav.focus.focusGlideHost
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.theme.scrimColor
import com.future.sharednav.theme.FutureShapes
import com.future.sharednav.focus.bringIntoViewOnFocus

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.future.futurelauncher.ui.*
import com.future.futurelauncher.ui.theme.FutureLauncherTheme
import com.future.sharednav.theme.FutureTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.future.sharednav.focus.animateFocusColor
import com.future.sharednav.focus.focusScale
import androidx.compose.runtime.getValue

class MainActivity : ComponentActivity() {
    // המכשיר האמיתי הוא מקלדת T9 בלבד בלי מסך מגע - מבטלים קלט מגע לגמרי כדי
    // שההתנהגות תישאר תואמת לחומרה האמיתית. לא פוגע בניווט/הפעלה במקשים -
    // dispatchKeyEvent הוא נתיב נפרד לגמרי מ-dispatchTouchEvent.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean = true

    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost
    private val APPWIDGET_HOST_ID = 1024

    private lateinit var pickWidgetLauncher: ActivityResultLauncher<Intent>
    private lateinit var configWidgetLauncher: ActivityResultLauncher<Intent>
    private lateinit var calendarPermissionLauncher: ActivityResultLauncher<String>

    private val viewModel: LauncherViewModel by viewModels()

    /**
     * שורת המצב של FutureUI שקופה מעל מסך הבית, אז שורת המערכת של אנדרואיד
     * (שמצוירת מתחתיה) חייבת להיות מוסתרת כאן - אחרת השעה והאייקונים מופיעים
     * פעמיים. המרווח העליון נשאר כמו קודם (גובה השורה המקורית גם כשהיא מוסתרת),
     * כדי שתוכן מסך הבית לא יזוז.
     */
    private fun hideSystemStatusBar() {
        val content = findViewById<android.view.View>(android.R.id.content) ?: return
        window.setDecorFitsSystemWindows(false)
        content.setOnApplyWindowInsetsListener { v, insets ->
            val top = insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars()).top
            val bottom = insets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom
            if (v.paddingTop != top || v.paddingBottom != bottom) v.setPadding(v.paddingLeft, top, v.paddingRight, bottom)
            insets
        }
        window.insetsController?.let {
            it.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            it.hide(android.view.WindowInsets.Type.statusBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // המערכת מחזירה את השורה אחרי דיאלוגים/מעבר אפליקציות
        if (hasFocus) window.insetsController?.hide(android.view.WindowInsets.Type.statusBars())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        appWidgetManager = AppWidgetManager.getInstance(this)
        com.future.futurelauncher.ui.GlassWidgetHost.forceNightForWidgets(this)
        appWidgetHost = com.future.futurelauncher.ui.GlassWidgetHost(this, APPWIDGET_HOST_ID)
        pruneOrphanedWidgetIds()
        viewModel.onWidgetRemoved = { id -> runCatching { appWidgetHost.deleteAppWidgetId(id) } }

        pickWidgetLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            // ACTION_APPWIDGET_BIND לא תמיד מחזיר את המזהה - שומרים אותו בצד.
            val appWidgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)?.takeIf { it != -1 } ?: pendingBindId
            pendingBindId = -1
            if (result.resultCode == RESULT_OK) {
                if (appWidgetId != -1) configureWidget(appWidgetId)
            } else {
                if (appWidgetId != -1) appWidgetHost.deleteAppWidgetId(appWidgetId)
            }
        }

        configWidgetLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val appWidgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
                if (appWidgetId != -1) {
                    completeAddWidget(appWidgetId)
                }
            } else {
                val appWidgetId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1) ?: -1
                if (appWidgetId != -1) appWidgetHost.deleteAppWidgetId(appWidgetId)
            }
        }

        // ווידג'ט "אירועים קרובים" קורא את היומן של המערכת - ההרשאה מתבקשת רק
        // כשהמשתמש לוחץ OK על הווידג'ט, ואחרי אישור הוא נטען מחדש מיד.
        // אותו מנגנון לכל ווידג'ט מובנה שצריך הרשאה (יומן, אנשי קשר, צעדים).
        calendarPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                BuiltinWidgetSignals.refresh++
            } else {
                Toast.makeText(this, tr(pendingPermissionWidget?.permissionDeniedText ?: "לא ניתנה הרשאה"), Toast.LENGTH_SHORT).show()
            }
            pendingPermissionWidget = null
        }

        window.setFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER,
            WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        hideSystemStatusBar()

        setContent {
            FutureLauncherTheme {
                // כמו בכל אפליקציה אחרת - RTL כפוי, גם אם שפת המערכת אחרת.
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection
                ) {
                    LauncherScreen(viewModel, onSelectWidget = { selectWidget() })
                }
            }
        }
    }

    fun getAppWidgetHost() = appWidgetHost
    fun getAppWidgetManager() = appWidgetManager

    private var pendingBindId = -1

    /**
     * ווידג'ט שנבחר בבורר של הלאנצ'ר (WidgetPickerScreen). אם המערכת כבר
     * מרשה ללאנצ'ר לקשר ווידג'טים - ישר; אחרת חלון האישור של המערכת.
     */
    fun bindWidget(info: android.appwidget.AppWidgetProviderInfo) {
        val id = appWidgetHost.allocateAppWidgetId()
        if (appWidgetManager.bindAppWidgetIdIfAllowed(id, info.provider)) {
            configureWidget(id)
        } else {
            pendingBindId = id
            pickWidgetLauncher.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            )
        }
    }

    private var pendingPermissionWidget: BuiltinWidget? = null

    /**
     * OK על ווידג'ט מובנה: פותח את האפליקציה שמזינה אותו (שעון, יומן, הגדרות).
     * ווידג'ט שצריך הרשאה (יומן, אנשי קשר, צעדים) ועוד לא קיבל אותה מבקש
     * אותה קודם ("פתח כדי לאשר גישה"); ווידג'ט עם פעולה משלו (צליל) מבצע אותה.
     */
    fun activateBuiltinWidget(kind: BuiltinWidget) {
        val permission = kind.permission
        if (permission != null && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            pendingPermissionWidget = kind
            runCatching { calendarPermissionLauncher.launch(permission) }
            return
        }
        if (com.future.futurelauncher.ui.performBuiltinWidgetAction(this, kind)) return
        val launch = packageManager.getLaunchIntentForPackage(kind.appPackage)
        if (launch == null) {
            Toast.makeText(this, getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
            return
        }
        try {
            LaunchMotion.start(this, launch)
        } catch (e: android.content.ActivityNotFoundException) {
            Toast.makeText(this, getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
        }
    }

    /** ווידג'ט מובנה שנבחר בבורר - נכנס לדף המוצג, בלי AppWidgetHost. */
    fun addBuiltinWidget(kind: BuiltinWidget) {
        if (!viewModel.addBuiltinWidget(kind, viewModel.visiblePage)) {
            Toast.makeText(this, tr("אין מספיק מקום פנוי בדף הזה לווידג'ט"), Toast.LENGTH_SHORT).show()
        }
    }

    /** אפליקציית הרקעים של FutureOS; בלעדיה - בורר הרקע של המערכת. */
    fun openWallpapers() {
        val wallpapers = Intent().setClassName("com.future.wallpapers", "com.future.wallpapers.MainActivity")
        try {
            startActivity(wallpapers)
        } catch (e: android.content.ActivityNotFoundException) {
            runCatching { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) }
        }
    }

    /**
     * מוחק מהמארח (AppWidgetHost) כל widgetId ש-AppWidgetManager כבר לא מכיר
     * (הספק שלו - App Widget Provider - הוסר או הושבת). "רפאים" כאלה נשארים
     * רשומים בשירות המערכת גם אחרי שהספק נעלם, ו-AppWidgetHost.stopListening/
     * startListening (שרצות בכל onStop/onStart, כלומר בכל פעם שנפתחת אפליקציה)
     * מנסות לחשב UID עבור כל widget רשום כולל הרפאים - NPE בצד השרת שמתפרץ
     * כ-RuntimeException לא-נתפסת וקורס את הלאנצ'ר (ראו onStop למטה).
     */
    private fun pruneOrphanedWidgetIds() {
        appWidgetHost.appWidgetIds.forEach { id ->
            if (appWidgetManager.getAppWidgetInfo(id) == null) {
                appWidgetHost.deleteAppWidgetId(id)
            }
        }
    }

    private var packageChangeReceiver: android.content.BroadcastReceiver? = null

    override fun onStart() {
        super.onStart()
        // הגנה משנית ל-pruneOrphanedWidgetIds (למקרה שספק נהיה "רפאים" בדיוק
        // בזמן שהלאנצ'ר ברקע, בין ה-onCreate האחרון להפעלה הבאה) - לא אמורה
        // לתפוס כלום בפועל, אבל startListening היא אותה קריאת בינדר בדיוק
        // שיכולה לקרוס באותה צורה אם בכל זאת נותר widget רפאים.
        try {
            appWidgetHost.startListening()
        } catch (e: Exception) {
            pruneOrphanedWidgetIds()
        }
        refreshHostedWidgets()

        // אפליקציות שהותקנו/הוסרו/הוחלפו אחרי הטעינה הראשונית של הרשימה חייבות
        // לגרום לרענון שלה, אחרת אפליקציה חדשה לעולם לא תופיע ואפליקציה שהוסרה
        // תמשיך להיראות "מותקנת" (וקריסה בלחיצה עליה - ראו fix מס' 1).
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: Intent?) {
                val packageName = intent?.data?.schemeSpecificPart
                if (intent?.action == Intent.ACTION_PACKAGE_REMOVED || intent?.action == Intent.ACTION_PACKAGE_REPLACED) {
                    if (packageName != null) {
                        com.future.futurelauncher.ui.evictAppIconCache(packageName)
                    }
                }
                viewModel.loadData(debounceMs = 400L)
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(receiver, filter)
        packageChangeReceiver = receiver
    }

    override fun onStop() {
        super.onStop()
        // ראו pruneOrphanedWidgetIds - זו הייתה נקודת הקריסה בפועל: stopListening
        // רץ בכל onStop, כלומר כל פעם שנפתחת אפליקציה מהלאנצ'ר, ו-RemoteException
        // מ-widget רפאים הופכת ל-"FutureLauncher stopped working" בלתי נתפסת.
        try {
            appWidgetHost.stopListening()
        } catch (e: Exception) {
            pruneOrphanedWidgetIds()
        }
        packageChangeReceiver?.let { unregisterReceiver(it) }
        packageChangeReceiver = null
    }

    private var lastWidgetRefresh = 0L

    /**
     * מבקש מכל ווידג'ט שמוצג במסך הבית לעדכן את התוכן שלו (APPWIDGET_UPDATE
     * ישירות לספק שלו). בלי זה ווידג'ט התעדכן רק במחזור של המערכת (חצי שעה,
     * או אף פעם - רוב הווידג'טים הוגדרו עם updatePeriodMillis=0), ומסך הבית
     * הציג נתונים ישנים: שיחה, הודעה או מעורר מלפני שעות. לכל היותר פעם בדקה.
     */
    private fun refreshHostedWidgets() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastWidgetRefresh < 60_000L) return
        lastWidgetRefresh = now
        appWidgetHost.appWidgetIds.forEach { requestWidgetRefresh(it) }
    }

    /**
     * APPWIDGET_UPDATE מוגן (רק המערכת שולחת אותו; מכאן הוא נזרק ב-SecurityException
     * ואף ווידג'ט לא התעדכן). ווידג'טי FutureOS מקבלים פעולת רענון משלהם
     * (FutureContentWidget.ACTION_REFRESH) בשידור מפורש לרכיב.
     */
    private fun requestWidgetRefresh(id: Int) {
        val provider = runCatching { appWidgetManager.getAppWidgetInfo(id)?.provider }.getOrNull() ?: return
        runCatching {
            sendBroadcast(
                Intent(com.future.sharednav.widget.FutureContentWidget.ACTION_REFRESH)
                    .setComponent(provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(id))
            )
        }
    }

    private fun selectWidget() {
        val appWidgetId = appWidgetHost.allocateAppWidgetId()
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }

        // כשההגבלה ל"אפליקציות ברירת מחדל בלבד" מופעלת, מגבילים את בורר
        // הווידג'טים של המערכת עצמו לרשימה מסוננת דרך EXTRA_CUSTOM_INFO/EXTRA_CUSTOM_EXTRAS
        // (ה-API הרשמי של AppWidgetManager.ACTION_APPWIDGET_PICK להצגת תת-קבוצה בלבד),
        // במקום לתת לבורר להציג ווידג'טים מכל אפליקציה מותקנת.
        if (viewModel.restrictToDefaultApps) {
            val allowedProviders = appWidgetManager.installedProviders.filter {
                com.future.futurelauncher.DefaultApps.isDefault(it.provider.packageName)
            }
            val customInfo = ArrayList(allowedProviders)
            val customExtras = ArrayList(allowedProviders.map { android.os.Bundle() })
            pickIntent.putParcelableArrayListExtra(AppWidgetManager.EXTRA_CUSTOM_INFO, customInfo)
            pickIntent.putParcelableArrayListExtra(AppWidgetManager.EXTRA_CUSTOM_EXTRAS, customExtras)
        }

        pickWidgetLauncher.launch(pickIntent)
    }

    private fun configureWidget(appWidgetId: Int) {
        val appWidgetInfo = appWidgetManager.getAppWidgetInfo(appWidgetId)
        if (appWidgetInfo == null) {
            // המזהה נשאר רשום אצל ה-host אם לא משחררים אותו (FL-19)
            appWidgetHost.deleteAppWidgetId(appWidgetId)
            return
        }
        if (appWidgetInfo.configure != null) {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                component = appWidgetInfo.configure
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            configWidgetLauncher.launch(intent)
        } else {
            completeAddWidget(appWidgetId)
        }
    }

    private fun completeAddWidget(appWidgetId: Int) {
        // Find the current page to add the widget to
        // This is a bit tricky without direct access to pager state here, but we can assume ViewModel knows or just pass 0
        // A better way is for LauncherScreen to observe a "PendingWidget" state in ViewModel.
        if (!viewModel.addWidget(appWidgetId, viewModel.visiblePage)) {
            appWidgetHost.deleteAppWidgetId(appWidgetId)
            Toast.makeText(this, tr("אין מספיק מקום פנוי בדף הזה לווידג'ט"), Toast.LENGTH_SHORT).show()
        } else {
            // העדכון של המערכת בקישור לא תמיד מגיע (ראינו ווידג'ט ריק) - מבקשים תוכן מיד
            requestWidgetRefresh(appWidgetId)
        }
    }
}

/**
 * לאן הפוקוס נוחת כשהוא מגיע למשבצת [i]. משבצת שווידג'ט רחב/גבוה "תופס"
 * (Empty עם isOccupiedBy) לא מצוירת בכלל (FixedLauncherGrid מדלג עליה), אז
 * פוקוס שנשאר עליה הוא פוקוס על כלום - במקומה נוחתים על הווידג'ט עצמו.
 * null = משבצת תפוסה של ווידג'ט שכבר לא קיים: אין עליה מה למקד.
 */
private fun focusTarget(items: List<LauncherItem>, i: Int): Int? {
    val cell = items.getOrNull(i) ?: return null
    val owner = (cell as? LauncherItem.Empty)?.isOccupiedBy ?: return i
    return items.indexOfFirst { it is LauncherItem.Widget && it.id == owner }.takeIf { it >= 0 }
}

/** מתקן מיקום פוקוס שיצא מהטווח או נפל על משבצת נסתרת (אחרי מעבר עמוד, הוספת ווידג'ט וכו'). */
private fun normalizeFocus(items: List<LauncherItem>, index: Int): Int {
    if (items.isEmpty()) return 0
    val clamped = index.coerceIn(0, items.size - 1)
    return focusTarget(items, clamped)
        ?: items.indices.firstOrNull { focusTarget(items, it) == it }
        ?: 0
}

@Composable
fun LauncherScreen(viewModel: LauncherViewModel, onSelectWidget: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val focusRequester = remember { FocusRequester() }

    val appWidgetHost = remember { (context as MainActivity).getAppWidgetHost() }

    val pages = viewModel.pages
    val pagerState = rememberPagerState(
        initialPage = viewModel.homePageIndex.coerceIn(0, maxOf(0, pages.size - 1)),
        pageCount = { maxOf(1, pages.size) }
    )

    val editModeScale by animateFloatAsState(
        if (viewModel.isEditMode) 0.95f else 1f,
        com.future.sharednav.theme.FutureMotion.Springs.layer(),
        label = "editModeScale",
    )
    // Icon Bloom: הבית נסוג לעומק כשאפליקציה נפתחת ממנו, ובחזרה "קולט" אותה -
    // גדל חזרה בקפיץ (ר' LaunchMotion). graphicsLayer בלבד.
    val homeDepth = remember { androidx.compose.animation.core.Animatable(1f) }
    val launcherGlide = com.future.sharednav.focus.rememberFocusGlideState()
    LaunchedEffect(com.future.futurelauncher.ui.LaunchMotion.launchTick) {
        if (com.future.futurelauncher.ui.LaunchMotion.launchTick > 0) {
            homeDepth.animateTo(0.88f, androidx.compose.animation.core.tween(240, easing = com.future.sharednav.theme.FutureMotion.EasingAccelerate))
        }
    }
    val scope = rememberCoroutineScope()
    var menuClickJob by remember { mutableStateOf<Job?>(null) }
    var lastMenuKeyUpTime by remember { mutableStateOf(0L) }
    var centerLongPressJob by remember { mutableStateOf<Job?>(null) }

    val currentPage = pagerState.currentPage
    val currentItems = pages.getOrNull(currentPage) ?: emptyList()
    LaunchedEffect(currentPage) { viewModel.visiblePage = currentPage }
    val theme = viewModel.theme
    val prefs = remember { LauncherPrefs(context) }
    val activity = context as MainActivity
    // מסכים מלאים (הגדרות, בחירת אפליקציה/ווידג'ט) - המקשים שלהם לא עוברים לרשת.
    val overlayOpen = viewModel.dialogState == LauncherDialog.LauncherSettings ||
        viewModel.dialogState == LauncherDialog.Widgets ||
        viewModel.dialogState is LauncherDialog.AppList
    LaunchedEffect(overlayOpen) { if (!overlayOpen) runCatching { focusRequester.requestFocus() } }
    // מעבר עמוד או הוספת ווידג'ט יכולים להשאיר את הפוקוס על משבצת שלא מצוירת
    // (תפוסה ע"י ווידג'ט) - ואז אין סמן בכלל. מתקנים מיד, לא רק בלחיצה הבאה.
    LaunchedEffect(currentPage, currentItems) {
        val fixed = normalizeFocus(currentItems, viewModel.focusedIndex)
        if (fixed != viewModel.focusedIndex) viewModel.focusedIndex = fixed
    }
    // כל המקשים של מסך הבית נקלטים ב-Box אחד. אם הפוקוס בורח ממנו - בעיקר לתוך
    // ה-View של ווידג'ט אפליקציה (AppWidgetHostView) שמבקש פוקוס כשהוא נטען -
    // החצים הולכים לווידג'ט ושום דבר לא זז, מאף כיוון. מחזירים אותו מיד.
    var homeHasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(homeHasFocus, overlayOpen, viewModel.dialogState) {
        if (!homeHasFocus && !overlayOpen && viewModel.dialogState == LauncherDialog.None) {
            delay(50)
            runCatching { focusRequester.requestFocus() }
        }
    }
    // המאזין למטה נרשם פעם אחת (Unit) - בלי State עדכני הוא ראה overlayOpen=false לתמיד (FL-05)
    val overlayOpenNow by rememberUpdatedState(overlayOpen)

    // מרענן את העיצוב המשותף (כהה/בהיר, צבע הדגשה) בכל חזרה למסך, כדי
    // שלשינויים שנעשו באפליקציית ההגדרות תהיה השפעה מיידית על הלאנצ'ר.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.loadTheme()
                if (com.future.futurelauncher.ui.LaunchMotion.onHomeResumed()) {
                    scope.launch {
                        homeDepth.snapTo(0.88f)
                        homeDepth.animateTo(1f, com.future.sharednav.theme.FutureMotion.Springs.layer())
                    }
                } else if (homeDepth.value != 1f) {
                    scope.launch { homeDepth.snapTo(1f) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // מקש Options הפיזי תמיד נחסם ברמת המערכת (FutureUI's StatusBarAccessibilityService
    // צורך אותו ללחיצה ארוכה ל"אפליקציות אחרונות") - שום KEYCODE_MENU לא באמת מגיע
    // לאפליקציה, אז הענף המקביל תחת onKeyEvent למטה אף פעם לא היה יורה (ראו אותה
    // הערה ב-Music/MusicNavHost.kt). לחיצה קצרה משודרת בשידור גלובלי
    // (ACTION_OPTIONS_SHORT_PRESS) - מכאן מגיע זיהוי הלחיצה הכפולה בפועל.
    DisposableEffect(Unit) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: Intent?) {
                // השידור גלובלי: Options בתוך אפליקציה אחרת הגיע גם לכאן ופתח ברקע
                // את תפריט האפליקציה הממוקדת - והוא חיכה פתוח ביציאה למסך הבית.
                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
                val now = SystemClock.elapsedRealtime()
                val isDoubleClick = now - lastMenuKeyUpTime < 350L
                lastMenuKeyUpTime = now

                if (isDoubleClick) {
                    menuClickJob?.cancel()
                    menuClickJob = null
                    lastMenuKeyUpTime = 0L
                    if (prefs.lockLayout && !viewModel.isEditMode) return
                    viewModel.isEditMode = !viewModel.isEditMode
                    if (viewModel.isEditMode) {
                        viewModel.editModeSelectedIndex = 0
                        viewModel.isTopBarFocused = false
                        viewModel.isLeftPlusFocused = false
                        viewModel.isRightPlusFocused = false
                        viewModel.isEditModeBottomBarFocused = true
                    } else {
                        viewModel.isTopBarFocused = false
                        viewModel.isLeftPlusFocused = false
                        viewModel.isRightPlusFocused = false
                        viewModel.isEditModeBottomBarFocused = false
                    }
                } else {
                    menuClickJob?.cancel()
                    menuClickJob = scope.launch {
                        delay(350)
                        if (!viewModel.isEditMode && !overlayOpenNow && !prefs.lockLayout) {
                            val freshItems = viewModel.pages.getOrNull(pagerState.currentPage) ?: emptyList()
                            val item = freshItems.getOrNull(viewModel.focusedIndex)
                            if (item != null) viewModel.dialogState = LauncherDialog.AppOptions(item)
                        }
                        menuClickJob = null
                    }
                }
            }
        }
        // רק FutureUI (או adb) - לא כל אפליקציה שמשדרת את הפעולה (ר' KeyPressBroadcasts)
        val filter = android.content.IntentFilter(com.future.sharednav.actions.FutureUIActions.ACTION_OPTIONS_SHORT_PRESS)
        com.future.sharednav.nav.KeyPressBroadcasts.register(context, receiver, filter)
        onDispose { com.future.sharednav.nav.KeyPressBroadcasts.unregister(context, receiver) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .onFocusChanged { homeHasFocus = it.isFocused }
            .focusable().bringIntoViewOnFocus()
            .onKeyEvent { keyEvent ->
                val index = normalizeFocus(currentItems, viewModel.focusedIndex)
                if (index != viewModel.focusedIndex) viewModel.focusedIndex = index
                if (overlayOpen) {
                    // המסך המלא מנווט בעצמו; כאן רק BACK סוגר אותו.
                    if (keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_BACK) {
                        if (keyEvent.type == KeyEventType.KeyUp) viewModel.dialogState = LauncherDialog.None
                        return@onKeyEvent true
                    }
                    return@onKeyEvent false
                }

                if (keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_ENTER) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        if (keyEvent.nativeKeyEvent.repeatCount == 0 && centerLongPressJob == null) {
                            centerLongPressJob = scope.launch {
                                delay(800)
                                if (!viewModel.isEditMode && !prefs.lockLayout) {
                                    viewModel.isReorderMode = !viewModel.isReorderMode
                                }
                                centerLongPressJob = null
                            }
                        }
                    } else if (keyEvent.type == KeyEventType.KeyUp) {
                        if (centerLongPressJob?.isActive == true) {
                            centerLongPressJob?.cancel()
                            centerLongPressJob = null
                            
                            if (viewModel.isReorderMode) {
                                viewModel.isReorderMode = false
                            } else if (viewModel.isTopBarFocused) {
                                if (viewModel.topBarSelectedIndex == 0) { // Home
                                    viewModel.homePageIndex = currentPage
                                    viewModel.savePages()
                                } else { // Trash
                                    // עמוד ריק נמחק מיד; עמוד עם תוכן - רק אחרי אישור.
                                    if (viewModel.pages.getOrNull(currentPage).orEmpty().all { it is LauncherItem.Empty }) {
                                        viewModel.removePage(currentPage)
                                    } else {
                                        viewModel.dialogState = LauncherDialog.ConfirmRemovePage(currentPage)
                                    }
                                }
                            } else if (viewModel.isLeftPlusFocused) {
                                // עוברים לעמוד החדש, כדי שיהיה ברור שהוא נוסף.
                                val newPage = currentPage
                                viewModel.addPage(newPage)
                                scope.launch { pagerState.animateScrollToPage(newPage) }
                            } else if (viewModel.isRightPlusFocused) {
                                val newPage = currentPage + 1
                                viewModel.addPage(newPage)
                                scope.launch { pagerState.animateScrollToPage(newPage) }
                            } else if (viewModel.isEditMode && viewModel.isEditModeBottomBarFocused) {
                                when (viewModel.editModeSelectedIndex) {
                                    0 -> viewModel.dialogState = LauncherDialog.LauncherSettings
                                    1 -> viewModel.dialogState = LauncherDialog.Widgets
                                    2 -> activity.openWallpapers()
                                    3 -> viewModel.dialogState = LauncherDialog.AppList
                                }
                            } else if (viewModel.isEditMode) {
                                // No functional button focused in Edit Mode, do nothing
                                // (grid interaction is intentionally disabled while editing)
                            } else {
                                val item = currentItems.getOrNull(index)
                                when (item) {
                                    is LauncherItem.App -> {
                                        try {
                                            com.future.futurelauncher.ui.LaunchMotion.start(context, item.resolveInfo.launchIntent())
                                        } catch (e: android.content.ActivityNotFoundException) {
                                            Toast.makeText(context, context.getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
                                            viewModel.loadData()
                                        } catch (e: SecurityException) {
                                            Toast.makeText(context, context.getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
                                            viewModel.loadData()
                                        }
                                    }
                                    is LauncherItem.Folder -> viewModel.dialogState = LauncherDialog.FolderView(item)
                                    is LauncherItem.Empty -> {
                                        if (item.isOccupiedBy == null) {
                                            viewModel.dialogState = LauncherDialog.EmptySlotOptions(currentPage, index)
                                        }
                                    }
                                    // ווידג'ט במכשיר בלי מגע: OK לוחץ על הפריט הלחיץ הראשון בו
                                    // (בדרך כלל הווידג'ט כולו פותח את האפליקציה שלו).
                                    is LauncherItem.Widget -> {
                                        val kind = item.builtinKind
                                        if (kind != null) activity.activateBuiltinWidget(kind)
                                        else if (item.builtin == null) com.future.futurelauncher.ui.WidgetViews.activate(item.widgetId)
                                    }
                                    else -> {}
                                }
                            }
                        }
                        centerLongPressJob = null
                    }
                    return@onKeyEvent true
                }

                if (keyEvent.type == KeyEventType.KeyDown) {
                    if (viewModel.isEditMode) {
                        // באדיט מוד הפוקוס חייב לשבת על אחד מפקדי המסגרת. אם אף דגל לא
                        // דלוק (למשל אחרי שחלון נסגר), חץ כלשהו מחזיר אותו לפס התחתון -
                        // אחרת כל ענפי החצים למטה לא עושים כלום והפוקוס "נעלם".
                        val dpad = keyEvent.nativeKeyEvent.keyCode in intArrayOf(
                            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                        )
                        if (dpad && !viewModel.isTopBarFocused && !viewModel.isLeftPlusFocused &&
                            !viewModel.isRightPlusFocused && !viewModel.isEditModeBottomBarFocused) {
                            viewModel.isEditModeBottomBarFocused = true
                            viewModel.editModeSelectedIndex = 0
                            return@onKeyEvent true
                        }
                        when (keyEvent.nativeKeyEvent.keyCode) {
                            AndroidKeyEvent.KEYCODE_BACK -> {
                                // חייב לאפס בדיוק כמו יציאה מאדיט מוד בלחיצה כפולה (למטה) -
                                // בלעדיו הדגלים האלה נשארים "תקועים" true, וב-DPAD_DOWN/UP/
                                // LEFT/RIGHT הבא במצב רגיל אחד מהם תופס במפתיע ובולם את
                                // הניווט (למשל isEditModeBottomBarFocused גורם ל"כבר בפס
                                // התחתון, לא לעשות כלום" גם כשכבר יצאנו מאדיט מוד).
                                viewModel.isEditMode = false
                                viewModel.isTopBarFocused = false
                                viewModel.isLeftPlusFocused = false
                                viewModel.isRightPlusFocused = false
                                viewModel.isEditModeBottomBarFocused = false
                                return@onKeyEvent true
                            }
                            // באדיט מוד הפוקוס נע במסגרת שסביב הרשת, לפי המיקום שלה על
                            // המסך (RTL): למעלה בית (מימין) ופח (משמאל); באמצע "+" מימין
                            // ו-"+" משמאל; למטה ארבעת הכפתורים, מימין לשמאל. כל חץ זז
                            // לשכן הקרוב באותו כיוון, ובקצה נעצר - קודם החצים קפצו בין
                            // שורות באלכסון (פח -> "+" הימני, כפתור שמאלי -> "+" הימני).
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                when {
                                    viewModel.isTopBarFocused -> {
                                        viewModel.isTopBarFocused = false
                                        if (viewModel.topBarSelectedIndex == 0) viewModel.isLeftPlusFocused = true
                                        else viewModel.isRightPlusFocused = true
                                    }
                                    viewModel.isLeftPlusFocused -> {
                                        viewModel.isLeftPlusFocused = false
                                        viewModel.isEditModeBottomBarFocused = true
                                        viewModel.editModeSelectedIndex = 0
                                    }
                                    viewModel.isRightPlusFocused -> {
                                        viewModel.isRightPlusFocused = false
                                        viewModel.isEditModeBottomBarFocused = true
                                        viewModel.editModeSelectedIndex = 3
                                    }
                                }
                                return@onKeyEvent true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                when {
                                    viewModel.isEditModeBottomBarFocused -> {
                                        viewModel.isEditModeBottomBarFocused = false
                                        if (viewModel.editModeSelectedIndex <= 1) viewModel.isLeftPlusFocused = true
                                        else viewModel.isRightPlusFocused = true
                                    }
                                    viewModel.isLeftPlusFocused -> {
                                        viewModel.isLeftPlusFocused = false
                                        viewModel.isTopBarFocused = true
                                        viewModel.topBarSelectedIndex = 0
                                    }
                                    viewModel.isRightPlusFocused -> {
                                        viewModel.isRightPlusFocused = false
                                        viewModel.isTopBarFocused = true
                                        viewModel.topBarSelectedIndex = 1
                                    }
                                }
                                return@onKeyEvent true
                            }
                            // המסך RTL: isLeftPlusFocused הוא ה-"+" הראשון בשורה, ולכן הוא
                            // מוצג בצד *ימין* (ומוסיף עמוד לפני הנוכחי), ו-isRightPlusFocused
                            // מוצג בצד שמאל. קודם החצים טופלו כאילו השמות הם הצד במסך:
                            // ← מה-"+" הימני קפץ לעמוד הבא במקום ל-"+" שמשמאל, ו-← מה-"+"
                            // השמאלי קפץ ימינה - הפוקוס נראה "תקוע" או זז הפוך.
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                when {
                                    viewModel.isTopBarFocused -> viewModel.topBarSelectedIndex = 1
                                    // "+" ימני -> ה-"+" השמאלי
                                    viewModel.isLeftPlusFocused -> {
                                        viewModel.isLeftPlusFocused = false
                                        viewModel.isRightPlusFocused = true
                                    }
                                    // "+" שמאלי (הקצה) -> העמוד הבא, כמו מהעמודה הקיצונית ברשת
                                    viewModel.isRightPlusFocused -> {
                                        if (currentPage < pages.size - 1) scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                                    }
                                    viewModel.isEditModeBottomBarFocused ->
                                        viewModel.editModeSelectedIndex = (viewModel.editModeSelectedIndex + 1).coerceAtMost(3)
                                }
                                return@onKeyEvent true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                when {
                                    viewModel.isTopBarFocused -> viewModel.topBarSelectedIndex = 0
                                    // "+" ימני (הקצה) -> העמוד הקודם
                                    viewModel.isLeftPlusFocused -> {
                                        if (currentPage > 0) scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
                                    }
                                    // "+" שמאלי -> ה-"+" הימני
                                    viewModel.isRightPlusFocused -> {
                                        viewModel.isRightPlusFocused = false
                                        viewModel.isLeftPlusFocused = true
                                    }
                                    viewModel.isEditModeBottomBarFocused ->
                                        viewModel.editModeSelectedIndex = (viewModel.editModeSelectedIndex - 1).coerceAtLeast(0)
                                }
                                return@onKeyEvent true
                            }
                        }
                    }

                    when (keyEvent.nativeKeyEvent.keyCode) {
                        AndroidKeyEvent.KEYCODE_BACK -> {
                            if (viewModel.isReorderMode) {
                                viewModel.isReorderMode = false
                                return@onKeyEvent true
                            }
                            if (viewModel.dialogState !is LauncherDialog.None) {
                                viewModel.dialogState = LauncherDialog.None
                                return@onKeyEvent true
                            }
                            // הלאנצ'ר הוא "דף הבית" של המכשיר - אסור לצריכת המקש הזו
                            // ליפול ל-fallback של המערכת (שעלול לסיים/למזער את ה-Activity
                            // של הלאנצ'ר עצמו ולהשאיר את המשתמש בלי מסך בית). אם לא נמצאים
                            // בדף הבית המוגדר, "חזור" מחזיר אליו - בדיוק כמו ברוב הלאנצ'רים;
                            // אם כבר בדף הבית, המקש נבלע ולא עושה כלום.
                            if (currentPage != viewModel.homePageIndex) {
                                scope.launch { pagerState.animateScrollToPage(viewModel.homePageIndex, animationSpec = com.future.sharednav.theme.FutureMotion.Springs.layer()) }
                            }
                            return@onKeyEvent true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (viewModel.isTopBarFocused) {
                                viewModel.isTopBarFocused = false
                                // Enter grid at roughly same horizontal position
                                viewModel.focusedIndex = if (viewModel.topBarSelectedIndex == 0) 1 else 2
                            } else if (viewModel.isLeftPlusFocused || viewModel.isRightPlusFocused) {
                                viewModel.isLeftPlusFocused = false
                                viewModel.isRightPlusFocused = false
                                viewModel.focusedIndex = 4 // Middle of grid
                            } else if (viewModel.isEditModeBottomBarFocused) {
                                // Already in bottom bar, do nothing or wrap
                            } else if (viewModel.isReorderMode) {
                                viewModel.moveItem(currentPage, index, dRow = 1, dCol = 0)
                            } else {
                                // יורדים מתחת לכל הגובה של הפריט (ווידג'ט 2x2 - שתי שורות),
                                // ומשבצת שווידג'ט תופס מביאה את הפוקוס אל הווידג'ט עצמו.
                                // קודם משבצות תפוסות דולגו, אז הווידג'ט עצמו לא היה בר-השגה.
                                val column = index % 4
                                val spanY = (currentItems.getOrNull(index) as? LauncherItem.Widget)?.spanY ?: 1
                                val rows = (currentItems.size + 3) / 4
                                val below = (index / 4 + spanY until rows).map { it * 4 + column }
                                val wrapped = if (prefs.wrapNavigation) (0 until index / 4).map { it * 4 + column } else emptyList()
                                (below + wrapped).firstNotNullOfOrNull { cell ->
                                    focusTarget(currentItems, cell)?.takeIf { it != index }
                                }?.let { viewModel.focusedIndex = it }
                            }
                            return@onKeyEvent true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                            if (viewModel.isReorderMode) {
                                viewModel.moveItem(currentPage, index, dRow = -1, dCol = 0)
                            } else if (currentItems.isNotEmpty()) {
                                // משבצת תפוסה מעל = הווידג'ט שתופס אותה (גם אם העוגן שלו
                                // בשורה גבוהה יותר). בקצה - עטיפה לשורה התחתונה.
                                val column = index % 4
                                val rows = (currentItems.size + 3) / 4
                                val spanY = (currentItems.getOrNull(index) as? LauncherItem.Widget)?.spanY ?: 1
                                val above = (index / 4 - 1 downTo 0).map { it * 4 + column }
                                val wrapped = if (prefs.wrapNavigation) {
                                    (rows - 1 downTo index / 4 + spanY).map { it * 4 + column }
                                } else emptyList()
                                (above + wrapped).firstNotNullOfOrNull { cell ->
                                    focusTarget(currentItems, cell)?.takeIf { it != index }
                                }?.let { viewModel.focusedIndex = it }
                            }
                            return@onKeyEvent true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (viewModel.isTopBarFocused) {
                                if (viewModel.topBarSelectedIndex < 1) viewModel.topBarSelectedIndex++
                                else {
                                    viewModel.isTopBarFocused = false
                                    viewModel.isRightPlusFocused = true
                                }
                            } else if (viewModel.isLeftPlusFocused) {
                                viewModel.isLeftPlusFocused = false
                                viewModel.isTopBarFocused = true
                                viewModel.topBarSelectedIndex = 0
                            } else if (viewModel.isReorderMode) {
                                // RTL: ← מתקדם בשורה. בקצה השורה (או כשהכל חסום עד הקצה) -
                                // לעמוד הבא, ורק אם המעבר הצליח הפוקוס והעמוד עוברים איתו.
                                if (viewModel.moveItem(currentPage, index, dRow = 0, dCol = 1) == null &&
                                    currentPage < pages.size - 1 && currentItems.getOrNull(index) !is LauncherItem.Widget
                                ) {
                                    val target = index - index % 4
                                    if (viewModel.moveItemBetweenPages(currentPage, index, currentPage + 1, target)) {
                                        viewModel.focusedIndex = target
                                        scope.launch { pagerState.animateScrollToPage(currentPage + 1, animationSpec = com.future.sharednav.theme.FutureMotion.Springs.layer()) }
                                    }
                                }
                            } else {
                                // RTL: ← מתקדם בשורה (index+1). מווידג'ט רחב ממשיכים מהקצה
                                // השמאלי שלו. קודם הרוחב לא נבדק מול קצה השורה, וחץ מווידג'ט
                                // ברוחב המסך קפץ לשורה הבאה במקום לעבור עמוד.
                                val spanX = (currentItems.getOrNull(index) as? LauncherItem.Widget)?.spanX ?: 1
                                val row = index / 4
                                val next = (index % 4 + spanX..3).map { row * 4 + it }.firstNotNullOfOrNull { cell ->
                                    focusTarget(currentItems, cell)?.takeIf { it != index }
                                }
                                if (next != null) viewModel.focusedIndex = next
                                else if (currentPage < pages.size - 1) scope.launch { pagerState.animateScrollToPage(currentPage + 1, animationSpec = com.future.sharednav.theme.FutureMotion.Springs.layer()) }
                            }
                            return@onKeyEvent true
                        }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (viewModel.isTopBarFocused) {
                                if (viewModel.topBarSelectedIndex > 0) viewModel.topBarSelectedIndex--
                                else {
                                    viewModel.isTopBarFocused = false
                                    viewModel.isLeftPlusFocused = true
                                }
                            } else if (viewModel.isRightPlusFocused) {
                                viewModel.isRightPlusFocused = false
                                viewModel.isTopBarFocused = true
                                viewModel.topBarSelectedIndex = 1
                            } else if (viewModel.isReorderMode) {
                                if (viewModel.moveItem(currentPage, index, dRow = 0, dCol = -1) == null &&
                                    currentPage > 0 && currentItems.getOrNull(index) !is LauncherItem.Widget
                                ) {
                                    val target = index - index % 4 + 3
                                    if (viewModel.moveItemBetweenPages(currentPage, index, currentPage - 1, target)) {
                                        viewModel.focusedIndex = target
                                        scope.launch { pagerState.animateScrollToPage(currentPage - 1, animationSpec = com.future.sharednav.theme.FutureMotion.Springs.layer()) }
                                    }
                                }
                            } else {
                                // RTL: → חוזר בשורה (index-1); משבצת תפוסה = הווידג'ט שתופס אותה.
                                val row = index / 4
                                val next = (index % 4 - 1 downTo 0).map { row * 4 + it }.firstNotNullOfOrNull { cell ->
                                    focusTarget(currentItems, cell)?.takeIf { it != index }
                                }
                                if (next != null) viewModel.focusedIndex = next
                                else if (currentPage > 0) scope.launch { pagerState.animateScrollToPage(currentPage - 1, animationSpec = com.future.sharednav.theme.FutureMotion.Springs.layer()) }
                            }
                            return@onKeyEvent true
                        }
                        else -> return@onKeyEvent false
                    }
                }
                return@onKeyEvent false
            }
    ) {
        if (prefs.dimWallpaper > 0) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = prefs.dimWallpaper / 100f)))
        }
        Column(modifier = Modifier.fillMaxSize()) {
            if (viewModel.isEditMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // תמיד FutureIcons.Home (לא Icons.Outlined) - הגרסה החלולה עם
                    // הקווים הדקים והפינות החדות בלטה לרעה ליד שאר האייקונים המעוגלים
                    // באפליקציה. "זה עמוד הבית הנוכחי" מסומן עכשיו באטימות מלאה במקום
                    // בהחלפת האייקון עצמו.
                    val isCurrentHome = currentPage == viewModel.homePageIndex
                    val isHomeFocused = viewModel.isTopBarFocused && viewModel.topBarSelectedIndex == 0
                    val homeColor by animateFocusColor(isHomeFocused, theme.accentColor, if (isCurrentHome) OnWallpaperColor else OnWallpaperColor.copy(alpha = 0.5f))
                    Icon(
                        imageVector = FutureIcons.Home,
                        contentDescription = stringResource(R.string.home), 
                        tint = homeColor, 
                        modifier = Modifier.size(32.dp).focusScale(isHomeFocused, focusedScale = 1.2f)
                    )
                    Spacer(modifier = Modifier.width(64.dp))
                    val isTrashFocused = viewModel.isTopBarFocused && viewModel.topBarSelectedIndex == 1
                    val trashColor by animateFocusColor(isTrashFocused, theme.accentColor, OnWallpaperColor)
                    Icon(
                        imageVector = FutureIcons.Delete, 
                        contentDescription = stringResource(R.string.trash), 
                        tint = trashColor, 
                        modifier = Modifier.size(32.dp).focusScale(isTrashFocused, focusedScale = 1.2f)
                    )
                }
            }

            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (viewModel.isEditMode) {
                    val leftPlusColor by animateFocusColor(viewModel.isLeftPlusFocused, theme.accentColor, OnWallpaperColor)
                    Icon(
                        FutureIcons.Add, 
                        contentDescription = null, 
                        tint = leftPlusColor,
                        modifier = Modifier.size(48.dp).padding(8.dp).focusScale(viewModel.isLeftPlusFocused, focusedScale = 1.2f)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(if (viewModel.isEditMode) 4.dp else 0.dp)
                        .then(
                            if (viewModel.isEditMode) Modifier.fillMaxWidth(0.85f).align(Alignment.CenterVertically)
                            else Modifier.fillMaxSize()
                        )
                        .graphicsLayer {
                            val depth = homeDepth.value
                            scaleX = editModeScale * depth
                            scaleY = editModeScale * depth
                            val depthAlpha = (0.35f + 0.65f * ((depth - 0.88f) / 0.12f)).coerceIn(0f, 1f)
                            alpha = (if (viewModel.isEditMode) 0.85f else 1f) * depthAlpha
                        }
                        .then(
                            if (viewModel.isEditMode) {
                                Modifier
                                    .background(Color.Black.copy(alpha = 0.2f), FutureShapes.xl)
                                    .border(2.dp, OnWallpaperColor.copy(alpha = 0.3f), FutureShapes.xl)
                            } else Modifier
                        )
                        // Elastic Focus: סמן אחד שמחליק ונמתח בין האייקונים (ר' FocusGlide)
                        .focusGlideHost(launcherGlide)
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(com.future.sharednav.focus.LocalFocusGlide provides launcherGlide) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = false,
                        // מכין מראש את הדף הבא/הקודם (טעינת אייקונים כלולה) כדי
                        // שהמעבר לא "ייתקע" ברגע שהוא מתחיל - זו הייתה הסיבה
                        // המרכזית לתחושת האיטיות.
                        beyondViewportPageCount = 1
                    ) { page ->
                        val pageItems = pages.getOrNull(page) ?: emptyList()

                        FixedLauncherGrid(
                            items = pageItems,
                            contentPadding = PaddingValues(
                                top = if (viewModel.isEditMode) 7.dp else 30.dp,
                                start = if (viewModel.isEditMode) 4.dp else 16.dp,
                                end = if (viewModel.isEditMode) 4.dp else 16.dp,
                                bottom = if (viewModel.isEditMode) 4.dp else 30.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy((if (viewModel.isEditMode) 2.dp else 8.dp)),
                            verticalArrangement = Arrangement.spacedBy(if (viewModel.isEditMode) 7.dp else 20.dp),
                            modifier = Modifier.fillMaxSize()
                        ) { indexInPage, item ->
                            ItemPanel(
                                item = item,
                                pm = pm,
                                isEditMode = viewModel.isEditMode,
                                isFocused = indexInPage == viewModel.focusedIndex && !viewModel.isEditMode && !viewModel.isTopBarFocused && !viewModel.isLeftPlusFocused && !viewModel.isRightPlusFocused,
                                isMoving = (indexInPage == viewModel.focusedIndex && viewModel.isReorderMode),
                                appWidgetHost = appWidgetHost,
                                theme = theme,
                                iconSizeStep = prefs.iconSize,
                                showLabel = prefs.showLabels,
                                largeLabel = prefs.largeLabels,
                            )
                        }
                    }
                    }
                }

                if (viewModel.isEditMode) {
                    val rightPlusColor by animateFocusColor(viewModel.isRightPlusFocused, theme.accentColor, OnWallpaperColor)
                    Icon(
                        FutureIcons.Add, 
                        contentDescription = null, 
                        tint = rightPlusColor,
                        modifier = Modifier.size(48.dp).padding(8.dp).focusScale(viewModel.isRightPlusFocused, focusedScale = 1.2f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (viewModel.isEditMode) 80.dp else 50.dp),
                contentAlignment = Alignment.Center
            ) {
                if (viewModel.isEditMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            // סרגל מעל טפט: ההכהיה של המערכת (60%) והפינות של משטח
                            // "זכוכית" (22dp) - לא 35% שחור ו-24dp, שאינם בסקאלה.
                            .background(
                                theme.scrimColor,
                                RoundedCornerShape(topStart = FutureShapes.radiusXl, topEnd = FutureShapes.radiusXl)
                            )
                            .border(
                                1.dp,
                                OnWallpaperColor.copy(alpha = 0.15f),
                                RoundedCornerShape(topStart = FutureShapes.radiusXl, topEnd = FutureShapes.radiusXl)
                            )
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EditModeButton(stringResource(R.string.settings), FutureIcons.Settings, viewModel.isEditModeBottomBarFocused && viewModel.editModeSelectedIndex == 0, theme = theme) {
                            viewModel.dialogState = LauncherDialog.LauncherSettings
                        }
                        EditModeButton(stringResource(R.string.widgets), FutureIcons.Widgets, viewModel.isEditModeBottomBarFocused && viewModel.editModeSelectedIndex == 1, theme = theme) {
                            viewModel.dialogState = LauncherDialog.Widgets
                        }
                        EditModeButton(stringResource(R.string.wallpaper), FutureIcons.Wallpaper, viewModel.isEditModeBottomBarFocused && viewModel.editModeSelectedIndex == 2, theme = theme) {
                            activity.openWallpapers()
                        }
                        EditModeButton(stringResource(R.string.apps), FutureIcons.Apps, viewModel.isEditModeBottomBarFocused && viewModel.editModeSelectedIndex == 3, theme = theme) {
                            viewModel.dialogState = LauncherDialog.AppList
                        }
                    }
                    // L3: גם במצב עריכה רואים באיזה עמוד נמצאים ובכמה עמודים יש.
                    PageDots(pages.size, pagerState.currentPage, Modifier.align(Alignment.TopCenter).padding(top = 2.dp))
                } else if (pages.size > 1 && prefs.showPageIndicator) {
                    PageDots(pages.size, pagerState.currentPage)
                }
            }
        }

        when (val dialog = viewModel.dialogState) {
            is LauncherDialog.AppOptions -> {
                AppOptionsDialog(
                    item = dialog.item,
                    onAddToFolder = { folderName ->
                        val newPages = viewModel.pages.toMutableList()
                        val currentPageItems = newPages[currentPage].toMutableList()
                        val itemToMove = dialog.item as? LauncherItem.App
                        // לפי מזהה, לא לפי שוויון: אחרי טעינה מחדש של הדף האובייקט כבר לא זהה (ResolveInfo)
                        val originalIndex = if (itemToMove != null) {
                            currentPageItems.indexOfFirst { it is LauncherItem.App && it.id == itemToMove.id }
                        } else -1
                        if (itemToMove != null && originalIndex != -1) {
                            val existingFolder = currentPageItems.find { it is LauncherItem.Folder && it.label == folderName } as? LauncherItem.Folder
                            if (existingFolder != null) {
                                existingFolder.apps.add(itemToMove)
                                currentPageItems[originalIndex] = LauncherItem.Empty()
                            } else {
                                val newFolder = LauncherItem.Folder(
                                    id = "folder:$folderName",
                                    label = folderName
                                )
                                newFolder.apps.add(itemToMove)
                                currentPageItems[originalIndex] = newFolder
                            }
                            newPages[currentPage] = currentPageItems
                            viewModel.pages = newPages
                            viewModel.savePages()
                        }
                        viewModel.dialogState = LauncherDialog.None
                    },
                    onRename = { newName ->
                        val newPages = viewModel.pages.toMutableList()
                        val currentPageItems = newPages[currentPage].toMutableList()
                        val itemToRename = dialog.item
                        // שם ריק = חזרה לשם המקורי של האפליקציה (ולא שם ריק על המסך)
                        itemToRename.customLabel = newName.trim().takeIf { it.isNotEmpty() }
                        newPages[currentPage] = currentPageItems
                        viewModel.pages = newPages
                        viewModel.savePages()
                        viewModel.dialogState = LauncherDialog.None
                    },
                    onResize = { spanX, spanY ->
                        val newPages = viewModel.pages.toMutableList()
                        val currentPageItems = newPages[currentPage].toMutableList()
                        val itemIndex = currentPageItems.indexOf(dialog.item)
                        val widgetItem = (dialog.item as? LauncherItem.Widget)
                            // ווידג'ט מובנה לא מצטמצם מתחת לשתי עמודות - אין מקום לטקסט
                            ?.takeUnless { it.builtinKind != null && spanX < it.builtinKind!!.minSpanX }
                        // הגודל החדש חייב להיכנס בתוך השורה (4 עמודות) ולהיות פנוי - או תא של הווידג'ט עצמו.
                        // אחרת הוא דורס אפליקציות/תיקיות שמתחתיו
                        val fits = widgetItem != null && itemIndex != -1 && (itemIndex % 4) + spanX <= 4 &&
                            (0 until spanY).all { y ->
                                (0 until spanX).all { x ->
                                    val idx = itemIndex + y * 4 + x
                                    idx == itemIndex || (idx < currentPageItems.size && currentPageItems[idx].let { c ->
                                        c is LauncherItem.Empty && (c.isOccupiedBy == null || c.isOccupiedBy == widgetItem?.id)
                                    })
                                }
                            }
                        if (widgetItem != null && itemIndex != -1 && !fits) {
                            Toast.makeText(viewModel.getApplication<android.app.Application>(), "אין מקום לגודל הזה", Toast.LENGTH_SHORT).show()
                        } else if (widgetItem != null && itemIndex != -1) {
                            val widget = widgetItem
                            widget.spanX = spanX
                            widget.spanY = spanY
                            currentPageItems.forEachIndexed { idx, it ->
                                if (it is LauncherItem.Empty && it.isOccupiedBy == widget.id) {
                                    currentPageItems[idx] = LauncherItem.Empty()
                                }
                            }
                            for (y in 0 until spanY) {
                                for (x in 0 until spanX) {
                                    if (x == 0 && y == 0) continue
                                    val occupiedIndex = itemIndex + y * 4 + x
                                    if (occupiedIndex < currentPageItems.size) {
                                        currentPageItems[occupiedIndex] = LauncherItem.Empty(id = "occupied:${widget.id}:$occupiedIndex").apply {
                                            isOccupiedBy = widget.id
                                        }
                                    }
                                }
                            }
                            newPages[currentPage] = currentPageItems
                            viewModel.pages = newPages
                            viewModel.savePages()
                        }
                    },
                    onRemove = { viewModel.dialogState = LauncherDialog.ConfirmRemoveItem(dialog.item) },
                    onDismiss = { viewModel.dialogState = LauncherDialog.None },
                    theme = theme
                )
            }
            is LauncherDialog.FolderView -> {
                FolderDialog(
                    folder = dialog.folder,
                    pm = pm,
                    onAppClick = { app ->
                        try {
                            com.future.futurelauncher.ui.LaunchMotion.start(context, app.resolveInfo.launchIntent())
                        } catch (e: android.content.ActivityNotFoundException) {
                            Toast.makeText(context, context.getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
                            viewModel.loadData()
                        } catch (e: SecurityException) {
                            Toast.makeText(context, context.getString(R.string.app_no_longer_installed), Toast.LENGTH_SHORT).show()
                            viewModel.loadData()
                        }
                        viewModel.dialogState = LauncherDialog.None
                    },
                    onDismiss = { viewModel.dialogState = LauncherDialog.None },
                    theme = theme
                )
            }
            LauncherDialog.LauncherSettings -> {
                LauncherSettingsScreen(
                    theme = theme,
                    prefs = prefs,
                    pageCount = pages.size,
                    currentPage = currentPage,
                    homePage = viewModel.homePageIndex,
                    restrictToDefaultApps = viewModel.restrictToDefaultApps,
                    onSetHome = {
                        viewModel.homePageIndex = currentPage
                        viewModel.savePages()
                    },
                    onAddPage = { viewModel.addPage(pages.size) },
                    onOpenWallpapers = { activity.openWallpapers() },
                    onOpenWidgets = { viewModel.dialogState = LauncherDialog.Widgets },
                    onResetLayout = {
                        viewModel.resetLayout()
                        viewModel.dialogState = LauncherDialog.None
                    },
                )
            }
            LauncherDialog.Widgets -> {
                WidgetPickerScreen(
                    theme = theme,
                    pm = pm,
                    restrictToDefaultApps = viewModel.restrictToDefaultApps,
                    onPick = { info ->
                        viewModel.dialogState = LauncherDialog.None
                        activity.bindWidget(info)
                    },
                    onPickBuiltin = { kind ->
                        viewModel.dialogState = LauncherDialog.None
                        activity.addBuiltinWidget(kind)
                    },
                )
            }
            is LauncherDialog.AppList -> {
                AppPickerScreen(
                    pm = pm,
                    theme = theme,
                    restrictToDefaultApps = viewModel.restrictToDefaultApps,
                    onUnlockCode = { viewModel.unlockAllApps() },
                    onPick = { app ->
                        val newPages = viewModel.pages.toMutableList()
                        val currentPageItems = newPages[currentPage].toMutableList()
                        
                        val pendingIndex = viewModel.pendingSlot?.let { if (it.first == currentPage) it.second else null }
                        // התא שנבחר חייב להיות עדיין ריק ולא תפוס (טעינה מחדש יכולה למלא אותו) (FL-06)
                        val pendingValid = pendingIndex != null && currentPageItems.getOrNull(pendingIndex).let {
                            it is LauncherItem.Empty && it.isOccupiedBy == null
                        }
                        val targetIndex = if (pendingValid) pendingIndex!!
                            else currentPageItems.indexOfFirst { it is LauncherItem.Empty && it.isOccupiedBy == null }
                        // אפליקציה שכבר על מסך הבית (בכל דף או תיקייה) לא נוספת פעמיים (FL-07)
                        val alreadyPlaced = viewModel.pages.any { page ->
                            page.any { it.id == app.id || (it is LauncherItem.Folder && it.apps.any { a -> a.id == app.id }) }
                        }

                        if (alreadyPlaced) {
                            Toast.makeText(activity, "האפליקציה כבר על מסך הבית", Toast.LENGTH_SHORT).show()
                        } else if (targetIndex != -1) {
                            currentPageItems[targetIndex] = app
                            newPages[currentPage] = currentPageItems
                            viewModel.pages = newPages
                            viewModel.savePages()
                            viewModel.pendingSlot = null
                            // הוספה מחדש של אפליקציה שהוסרה - מבטלים את הסימון, אחרת תיעלם בטעינה הבאה
                            if (app is LauncherItem.App) viewModel.unmarkAppRemoved(app.id)
                        } else {
                            // בלי שורה ריקה האפליקציה לא נוספת - מודיעים במקום לסגור בשקט
                            Toast.makeText(activity, "אין מקום פנוי בדף הזה", Toast.LENGTH_SHORT).show()
                        }
                        viewModel.dialogState = LauncherDialog.None
                    },
                    onDismiss = {
                        viewModel.pendingSlot = null
                        viewModel.dialogState = LauncherDialog.None
                    },
                )
            }
            is LauncherDialog.EmptySlotOptions -> {
                EmptySlotOptionsDialog(
                    theme = theme,
                    onAddApp = {
                        viewModel.pendingSlot = dialog.pageIndex to dialog.itemIndex
                        viewModel.dialogState = LauncherDialog.AppList
                    },
                    onAddFolder = { folderName ->
                        viewModel.addFolder(dialog.pageIndex, dialog.itemIndex, folderName)
                        viewModel.dialogState = LauncherDialog.None
                    },
                    onDismiss = { viewModel.dialogState = LauncherDialog.None }
                )
            }
            is LauncherDialog.ConfirmRemoveItem -> {
                com.future.sharednav.components.ConfirmDialog(
                    message = "להסיר את ${dialog.item.customLabel ?: dialog.item.label} ממסך הבית?",
                    theme = theme,
                    confirmLabel = "הסר",
                    onCancel = { viewModel.dialogState = LauncherDialog.None },
                    onConfirm = {
                        val indexToRemove = currentItems.indexOf(dialog.item)
                        if (indexToRemove != -1) viewModel.removeItem(currentPage, indexToRemove)
                        viewModel.dialogState = LauncherDialog.None
                    },
                )
            }
            is LauncherDialog.ConfirmRemovePage -> {
                com.future.sharednav.components.ConfirmDialog(
                    message = "למחוק את העמוד ואת כל מה שבו?",
                    theme = theme,
                    onCancel = { viewModel.dialogState = LauncherDialog.None },
                    onConfirm = {
                        viewModel.dialogState = LauncherDialog.None
                        viewModel.removePage(dialog.pageIndex)
                    },
                )
            }
            LauncherDialog.None -> {}
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
}

/**
 * מחוון העמודים. הנקודות לבנות עם קו מתאר כהה: נקודה לא-פעילה (לבן שקוף בלי
 * מתאר) נעלמה על טפט בהיר (L2). הפעילה ארוכה יותר, כך שאפשר להבחין גם בלי צבע.
 */
@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { index ->
            val active = index == current
            Box(
                modifier = Modifier
                    .padding(3.dp)
                    .size(width = if (active) 14.dp else 7.dp, height = 7.dp)
                    .clip(FutureShapes.pill)
                    .background(if (active) OnWallpaperColor else OnWallpaperColor.copy(alpha = 0.6f))
                    .border(1.dp, Color.Black.copy(alpha = 0.45f), FutureShapes.pill)
            )
        }
    }
}
