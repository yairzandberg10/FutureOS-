package com.future.futurelauncher.ui

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.future.futurelauncher.DefaultApps
import com.future.futurelauncher.DeveloperApps
import com.future.futurelauncher.MainActivity
import com.future.sharednav.theme.ThemeClient
import com.future.sharednav.theme.FutureTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import java.util.UUID

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val pm = context.packageManager
    private val appWidgetManager = AppWidgetManager.getInstance(context)
    
    var pages by mutableStateOf<List<List<LauncherItem>>>(listOf(List(16) { LauncherItem.Empty() }))
    var homePageIndex by mutableStateOf(0)
    /** הדף שמוצג כרגע (מתעדכן מה-Pager) - ווידג'ט חדש נכנס לדף הזה, לא לדף הבית. */
    var visiblePage by mutableStateOf(0)
    var dialogState by mutableStateOf<LauncherDialog>(LauncherDialog.None)
    var focusedIndex by mutableStateOf(0)
    var pendingSlot by mutableStateOf<Pair<Int, Int>?>(null)
    var isEditMode by mutableStateOf(false)
    var isReorderMode by mutableStateOf(false)
    var isTopBarFocused by mutableStateOf(false)
    var topBarSelectedIndex by mutableStateOf(0)
    var isLeftPlusFocused by mutableStateOf(false)
    var isRightPlusFocused by mutableStateOf(false)
    var isEditModeBottomBarFocused by mutableStateOf(false)
    var editModeSelectedIndex by mutableStateOf(0)
    var theme by mutableStateOf(FutureTheme())
    var restrictToDefaultApps by mutableStateOf(true)
        private set
    private var relockJob: Job? = null

    /**
     * נקרא כשווידג'ט יורד ממסך הבית, כדי שה-Activity ישחרר את המזהה שלו ב-
     * AppWidgetHost. בלי זה המזהה נשאר רשום, והספק המשיך לקבל עדכונים (ולהתעורר
     * ברקע) בשביל ווידג'ט שכבר לא מוצג בשום מקום.
     */
    var onWidgetRemoved: ((Int) -> Unit)? = null

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_PAGES_COUNT = "pages_count"
        private const val KEY_PAGE_PREFIX = "page_"
        private const val KEY_HOME_PAGE = "home_page"
        private const val KEY_REMOVED_APPS = "removed_app_ids"
        private const val UNLOCK_DURATION_MS = 60_000L
        const val GRID_COLUMNS = 4
        const val GRID_ROWS = 4
    }

    init {
        loadData()
        loadTheme()
    }

    /** אין הגדרה גלויה למשתמש להסרת ההגבלה - היא נפתחת רק דרך קוד סודי (5357)
     *  בתוך בורר האפליקציות, ונשארת פתוחה לדקה אחת בלבד ואז נסגרת שוב מעצמה -
     *  אין שום פעולה להסיר את הנעילה מוקדם או "לחזור אחורה" מהמצב הזה, רק הטיימר. */
    fun unlockAllApps() {
        restrictToDefaultApps = false
        relockJob?.cancel()
        relockJob = viewModelScope.launch {
            delay(UNLOCK_DURATION_MS)
            restrictToDefaultApps = true
        }
    }

    // אותה בדיקה בדיוק כמו SystemInteractor.isDeveloperModeEnabled ב-Settings - קריאה
    // ציבורית שלא דורשת הרשאה מיוחדת, ולכן אפשר לבדוק אותה גם כאן בלי תלות מודול.
    private fun isDeveloperModeEnabled(): Boolean =
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0

    // מקור האמת לעיצוב (כהה/בהיר, צבע הדגשה) הוא ThemeProvider של FutureUI -
    // משותף בין כל אפליקציות FutureOS, לא רק תוך-אפליקציה.
    fun loadTheme() {
        // cachedTheme: IPC אחד ואז מטמון שמתאפס בשינוי עיצוב, לא בכל חזרה למסך (FL-13)
        val shared = ThemeClient.cachedTheme(context)
        theme = FutureTheme(isDarkMode = shared.isDarkMode, accentColor = Color(shared.primaryColor))
    }

    private var loadJob: Job? = null

    /**
     * [debounceMs] > 0 לשידורי התקנה/הסרה: טעינה אחת אחרי שהסתדרו, וטעינה ישנה
     * שעוד רצה מבוטלת כדי שלא תדרוס פריסה חדשה (FL-14).
     */
    fun loadData(debounceMs: Long = 0L) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            val (savedPagesJsons, savedHomeIndex) = loadPagesFromPrefs()
            homePageIndex = savedHomeIndex
            val removedIds = loadRemovedAppIds()

            // pm.queryIntentActivities ו-loadLabel הם קריאות דיסק/binder אמיתיות -
            // הרצה שלהן ב-Dispatchers.Main (ברירת המחדל של viewModelScope) חוסמת
            // את ה-UI thread ועלולה לגרום ל-ANR, בעיקר עם הרבה אפליקציות מותקנות.
            val apps = withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val devModeEnabled = isDeveloperModeEnabled()
                // אפליקציות שהוסרו במפורש ממסך הבית (removeItem) לא חוזרות אוטומטית -
                // "הוסר" אומר הוסר, לא "עדיין לא מוצג". הן עדיין מותקנות ונגישות דרך
                // "הוספת אפליקציה" בעריכה, פשוט לא נדחפות מחדש בכל טעינה.
                pm.queryIntentActivities(intent, 0).mapNotNull { resolveInfo ->
                    val packageName = resolveInfo.activityInfo.packageName
                    val activityName = resolveInfo.activityInfo.name
                    val stableId = "app:$packageName/$activityName"
                    if (stableId in removedIds) return@mapNotNull null
                    // טרמינל/לאנצ'ר/SystemUI לא מוצגים למשתמש רגיל - ראו DeveloperApps.
                    if (!devModeEnabled && DeveloperApps.isDeveloperOnly(packageName)) return@mapNotNull null
                    LauncherItem.App(
                        id = stableId,
                        resolveInfo = resolveInfo,
                        label = resolveInfo.loadLabel(pm).toString()
                    )
                }
            }

            // פענוח האייקונים מתחיל כבר עכשיו ברקע, במקביל לבניית הדפים, כדי
            // שכשמסך הבית מורכב לראשונה הם כבר במטמון (ר' rememberAppIcon).
            launch(Dispatchers.IO) {
                apps.forEach { app -> runCatching { AppIconCache.load(pm, app.resolveInfo) } }
            }

            if (savedPagesJsons.isNotEmpty()) {
                val reconstructedPages = mutableListOf<List<LauncherItem>>()
                val remainingApps = apps.toMutableList()

                savedPagesJsons.forEach { pageJson ->
                    val pageItems = mutableListOf<LauncherItem>()
                    // דף שנשמר חלקית (כתיבה שנקטעה כשהדיסק מלא) זרק קודם JSONException
                    // בכל פתיחה - לאנצ'ר שקורס בלולאה משאיר את המכשיר בלי מסך בית.
                    // דף פגום נטען כדף ריק, והאפליקציות שלו חוזרות לעמוד חדש.
                    val jsonArray = runCatching { JSONArray(pageJson) }.getOrElse { JSONArray() }

                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.optJSONObject(i) ?: continue
                        if (!obj.has("id") || obj.isNull("id")) continue
                        val id = obj.optString("id")
                        val rawType = obj.optString("type", "app")
                        val type = if (rawType == "widget" && obj.has("builtin") && !obj.isNull("builtin")) "builtin_widget" else rawType
                        val label = obj.optString("label", "")
                        val customLabel = if (obj.isNull("customLabel")) null else obj.optString("customLabel")

                        val item = when (type) {
                            "app" -> {
                                val app = remainingApps.find { it.id == id }
                                if (app != null) {
                                    remainingApps.remove(app)
                                    app.apply { this.customLabel = customLabel }
                                } else {
                                    LauncherItem.Empty()
                                }
                            }
                            "folder" -> {
                                val folder = LauncherItem.Folder(id = id, label = label)
                                folder.customLabel = customLabel
                                val appsArray = obj.optJSONArray("apps")
                                if (appsArray != null) {
                                    for (j in 0 until appsArray.length()) {
                                        // פריט פגום בתיקייה לא מפיל את הטעינה (FL-17)
                                        val appId = appsArray.optString(j, "")
                                        if (appId.isEmpty()) continue
                                        val app = remainingApps.find { it.id == appId }
                                        if (app != null) {
                                            remainingApps.remove(app)
                                            folder.apps.add(app)
                                        }
                                    }
                                }
                                folder
                            }
                            // ווידג'ט מובנה (שעון, אירועים, סוללה) - אין לו widgetId ואין
                            // מה לבדוק מול AppWidgetManager. סוג לא מוכר (גרסה עתידית
                            // שהוחזרה אחורה) נטען כתא ריק.
                            "builtin_widget" -> {
                                val kind = BuiltinWidget.fromKey(obj.optString("builtin"))
                                if (kind == null) {
                                    LauncherItem.Empty(id = id)
                                } else {
                                    LauncherItem.Widget(
                                        id = id,
                                        widgetId = -1,
                                        label = label.ifBlank { kind.title },
                                        spanX = obj.optInt("spanX", kind.defaultSpanX).coerceIn(kind.minSpanX, GRID_COLUMNS),
                                        spanY = obj.optInt("spanY", kind.defaultSpanY).coerceIn(1, GRID_ROWS),
                                        builtin = kind.key,
                                    ).apply { this.customLabel = customLabel }
                                }
                            }
                            "widget" -> {
                                val widgetId = obj.optInt("widgetId", -1)
                                // ספק שהוסר/הושבת מאז ההוספה משאיר widgetId "רפאים" -
                                // getAppWidgetInfo מחזיר null עבורו, ובלי הבדיקה הזו
                                // המשבצת הייתה נשארת ריבוע שבור לצמיתות (ראו גם
                                // MainActivity.pruneOrphanedWidgetIds לתיקון המקביל
                                // בצד ה-host).
                                if (widgetId == -1 || appWidgetManager.getAppWidgetInfo(widgetId) == null) {
                                    LauncherItem.Empty(id = id)
                                } else {
                                    LauncherItem.Widget(
                                        id = id,
                                        widgetId = widgetId,
                                        label = label,
                                        spanX = obj.optInt("spanX", 1),
                                        spanY = obj.optInt("spanY", 1)
                                    ).apply { this.customLabel = customLabel }
                                }
                            }
                            else -> {
                                LauncherItem.Empty(id = id).apply {
                                    this.isOccupiedBy = if (obj.isNull("occupiedBy")) null else obj.optString("occupiedBy")
                                }
                            }
                        }
                        pageItems.add(item)
                    }
                    while (pageItems.size < 16) pageItems.add(LauncherItem.Empty())
                    // תאים תפוסים של ווידג'ט שנעלם לא נשארים "רפאים" (FL-04)
                    recalculateOccupiedSlots(pageItems)
                    reconstructedPages.add(pageItems)
                }

                // רק אפליקציות ברירת מחדל (+פיקוד העורף) נדחפות אוטומטית לעמוד חדש -
                // אפליקציה שהותקנה ואינה בהיתר פשוט לא תופיע, בדיוק כמו שלא הייתה
                // מותקנת; היא עדיין ניתנת להוספה ידנית דרך בורר האפליקציות בזמן
                // שההגבלה פתוחה זמנית (קוד 5357). אפליקציה שכבר הוצבה בעבר בפריסה
                // השמורה (למעלה) ממשיכה להיפתר בלי קשר להגבלה - היא לא "נעלמת".
                val newDefaultApps = remainingApps.filter { DefaultApps.isDefault(it.resolveInfo.activityInfo.packageName) }
                if (newDefaultApps.isNotEmpty()) {
                    val sortedRemaining = newDefaultApps.sortedBy { it.label.lowercase() }
                    sortedRemaining.chunked(16).forEach { chunk ->
                        val newPage = chunk.toMutableList<LauncherItem>()
                        while (newPage.size < 16) newPage.add(LauncherItem.Empty())
                        reconstructedPages.add(newPage)
                    }
                }
                pages = reconstructedPages
            } else {
                // פריסת ברירת מחדל (מכשיר חדש / אחרי איפוס פריסה) - רק אפליקציות
                // FutureOS ופיקוד העורף, לא כל אפליקציה עם סמל שמותקנת במכשיר.
                val sortedApps = apps
                    .filter { DefaultApps.isDefault(it.resolveInfo.activityInfo.packageName) }
                    .sortedBy { it.label.lowercase() }
                val initialPages = sortedApps.chunked(16).map { chunk ->
                    val page = chunk.toMutableList<LauncherItem>()
                    while (page.size < 16) page.add(LauncherItem.Empty())
                    page.toList()
                }
                pages = if (initialPages.isEmpty()) listOf(List(16) { LauncherItem.Empty() }) else initialPages
            }
            // אינדקס שמור מחוץ לטווח הדפים (למשל אחרי מחיקת דף) לא נשאר (FL-18)
            homePageIndex = homePageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        }
    }

    private fun loadRemovedAppIds(): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_REMOVED_APPS, emptySet()) ?: emptySet()
    }

    /** אפליקציה שהוסרה וחזרה למסך במפורש (הוספה מחדש) - לא נשארת מסומנת כ"הוסרה" לטעינה הבאה. */
    fun unmarkAppRemoved(appId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = loadRemovedAppIds().toMutableSet()
        if (current.remove(appId)) prefs.edit().putStringSet(KEY_REMOVED_APPS, current).apply()
    }

    private fun markAppRemoved(appId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = loadRemovedAppIds().toMutableSet()
        current.add(appId)
        prefs.edit().putStringSet(KEY_REMOVED_APPS, current).apply()
    }

    private fun loadPagesFromPrefs(): Pair<List<String>, Int> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pagesCount = prefs.getInt(KEY_PAGES_COUNT, 0)
        val homePage = prefs.getInt(KEY_HOME_PAGE, 0)
        val pagesJsons = mutableListOf<String>()
        for (i in 0 until pagesCount) {
            prefs.getString(KEY_PAGE_PREFIX + i, null)?.let { pagesJsons.add(it) }
        }
        return pagesJsons to homePage
    }

    fun savePages() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.putInt(KEY_PAGES_COUNT, pages.size)
        editor.putInt(KEY_HOME_PAGE, homePageIndex)
        pages.forEachIndexed { index, pageItems ->
            val jsonArray = JSONArray()
            pageItems.forEach { item ->
                val obj = JSONObject()
                obj.put("id", item.id)
                obj.put("label", item.label)
                obj.put("customLabel", item.customLabel)
                when (item) {
                    is LauncherItem.App -> obj.put("type", "app")
                    is LauncherItem.Folder -> {
                        obj.put("type", "folder")
                        val appIds = JSONArray()
                        item.apps.forEach { appIds.put(it.id) }
                        obj.put("apps", appIds)
                    }
                    is LauncherItem.Widget -> {
                        obj.put("type", "widget")
                        obj.put("widgetId", item.widgetId)
                        obj.put("spanX", item.spanX)
                        obj.put("spanY", item.spanY)
                        // גרסה ישנה של הלאנצ'ר רואה widgetId=-1 וטוענת תא ריק - לא קורסת
                        if (item.builtin != null) obj.put("builtin", item.builtin)
                    }
                    is LauncherItem.Empty -> {
                        obj.put("type", "empty")
                        obj.put("occupiedBy", item.isOccupiedBy)
                    }
                }
                jsonArray.put(obj)
            }
            editor.putString(KEY_PAGE_PREFIX + index, jsonArray.toString())
        }
        editor.apply()
    }

    /**
     * גודל הווידג'ט ברשת 4x4 לפי מה שהספק מבקש: targetCellWidth/Height (API 31)
     * אם הוגדרו, אחרת הנוסחה הקלאסית של אנדרואיד ((dp + 30) / 70). קודם כל
     * ווידג'ט נכנס בתא אחד של 1x1 - שעון או לוח שנה נדחסו לגודל אייקון.
     */
    private fun spanFor(info: android.appwidget.AppWidgetProviderInfo): Pair<Int, Int> {
        val density = context.resources.displayMetrics.density
        val w = if (info.targetCellWidth > 0) info.targetCellWidth else (((info.minWidth / density) + 30) / 70).toInt()
        val h = if (info.targetCellHeight > 0) info.targetCellHeight else (((info.minHeight / density) + 30) / 70).toInt()
        return w.coerceIn(1, GRID_COLUMNS) to h.coerceIn(1, GRID_ROWS)
    }

    /** התא הראשון (משמאל-למעלה ברשת) שממנו ווידג'ט בגודל הזה נכנס כולו לתאים ריקים. */
    private fun findPlacement(items: List<LauncherItem>, spanX: Int, spanY: Int, preferred: Int?): Int {
        fun fits(start: Int): Boolean {
            val col = start % GRID_COLUMNS
            val row = start / GRID_COLUMNS
            if (col + spanX > GRID_COLUMNS || row + spanY > GRID_ROWS) return false
            for (y in 0 until spanY) for (x in 0 until spanX) {
                val cell = items.getOrNull(start + y * GRID_COLUMNS + x) ?: return false
                if (cell !is LauncherItem.Empty || cell.isOccupiedBy != null) return false
            }
            return true
        }
        if (preferred != null && fits(preferred)) return preferred
        return items.indices.firstOrNull { fits(it) } ?: -1
    }

    /** מחזיר false אם אין בדף מקום פנוי בגודל של הווידג'ט. */
    fun addWidget(widgetId: Int, currentPage: Int): Boolean {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val widgetInfo = appWidgetManager.getAppWidgetInfo(widgetId) ?: return false
        val (spanX, spanY) = spanFor(widgetInfo)
        return placeWidget(currentPage, spanX, spanY, minSpanX = 1) { sx, sy ->
            LauncherItem.Widget(
                id = "widget:${UUID.randomUUID()}",
                widgetId = widgetId,
                label = widgetInfo.loadLabel(pm) ?: context.getString(com.future.futurelauncher.R.string.widget_default_label),
                spanX = sx,
                spanY = sy,
            )
        }
    }

    /** ווידג'ט מובנה (שעון, אירועים, סוללה) - בלי AppWidgetHost. false אם אין מקום. */
    fun addBuiltinWidget(kind: BuiltinWidget, currentPage: Int): Boolean =
        placeWidget(currentPage, kind.defaultSpanX, kind.defaultSpanY, minSpanX = kind.minSpanX) { sx, sy ->
            LauncherItem.Widget(
                id = "widget:${UUID.randomUUID()}",
                widgetId = -1,
                label = kind.title,
                spanX = sx,
                spanY = sy,
                builtin = kind.key,
            )
        }

    private fun placeWidget(
        currentPage: Int,
        spanX: Int,
        spanY: Int,
        minSpanX: Int,
        create: (Int, Int) -> LauncherItem.Widget,
    ): Boolean {
        val page = currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

        val newPages = pages.toMutableList()
        val currentPageItems = newPages[page].toMutableList()
        val preferred = pendingSlot?.let { if (it.first == page) it.second else null }

        // אם לא נכנס בגודל המלא - מנסים לצמצם (קודם גובה, אחר כך רוחב) לפני שמוותרים.
        var sx = spanX
        var sy = spanY
        var targetIndex = findPlacement(currentPageItems, sx, sy, preferred)
        while (targetIndex == -1 && (sx > minSpanX || sy > 1)) {
            if (sy > 1) sy-- else sx--
            targetIndex = findPlacement(currentPageItems, sx, sy, preferred)
        }
        if (targetIndex == -1) return false

        val newWidget = create(sx, sy)
        currentPageItems[targetIndex] = newWidget
        recalculateOccupiedSlots(currentPageItems)
        newPages[page] = currentPageItems
        pages = newPages
        focusedIndex = targetIndex
        savePages()
        pendingSlot = null
        return true
    }

    fun addFolder(pageIndex: Int, itemIndex: Int, name: String) {
        val newPages = pages.toMutableList()
        val pageItems = newPages[pageIndex].toMutableList()
        pageItems[itemIndex] = LauncherItem.Folder(
            id = "folder:${UUID.randomUUID()}",
            label = name
        )
        newPages[pageIndex] = pageItems
        pages = newPages
        savePages()
    }

    /**
     * האם כל ווידג'ט בדף נכנס כולו לרשת ולא מכסה פריט אחר. החלפה/העברה שבה
     * ווידג'ט 2x2 נחת ליד הקצה או על אפליקציות הציגה קודם ווידג'ט שגולש
     * מהרשת או מצויר מעל אייקונים (recalculateOccupiedSlots מסמן רק תאים ריקים).
     */
    private fun widgetsFit(items: List<LauncherItem>): Boolean {
        items.forEachIndexed { idx, item ->
            if (item !is LauncherItem.Widget) return@forEachIndexed
            val col = idx % GRID_COLUMNS
            val row = idx / GRID_COLUMNS
            if (col + item.spanX > GRID_COLUMNS || row + item.spanY > GRID_ROWS) return false
            for (y in 0 until item.spanY) for (x in 0 until item.spanX) {
                if (x == 0 && y == 0) continue
                val cell = items.getOrNull(idx + y * GRID_COLUMNS + x) ?: return false
                if (cell !is LauncherItem.Empty) return false
                if (cell.isOccupiedBy != null && cell.isOccupiedBy != item.id) return false
            }
        }
        return true
    }

    fun recalculateOccupiedSlots(items: MutableList<LauncherItem>) {
        items.forEachIndexed { _, item ->
            if (item is LauncherItem.Empty) item.isOccupiedBy = null
        }
        items.forEachIndexed { idx, item ->
            if (item is LauncherItem.Widget) {
                for (y in 0 until item.spanY) {
                    for (x in 0 until item.spanX) {
                        if (x == 0 && y == 0) continue
                        val occupiedIndex = idx + y * GRID_COLUMNS + x
                        if (occupiedIndex < items.size && items[occupiedIndex] is LauncherItem.Empty) {
                            (items[occupiedIndex] as LauncherItem.Empty).isOccupiedBy = item.id
                        }
                    }
                }
            }
        }
    }

    fun removeItem(pageIndex: Int, itemIndex: Int) {
        val newPages = pages.toMutableList()
        val pageItems = newPages[pageIndex].toMutableList()
        val item = pageItems[itemIndex]

        if (item is LauncherItem.App) {
            markAppRemoved(item.id)
        }
        // האפליקציות שבתוך תיקייה שנמחקה - כמו ב-removePage. קודם הן חזרו בטעינה
        // הבאה לעמוד חדש בסוף, כאילו הותקנו עכשיו.
        if (item is LauncherItem.Folder) {
            item.apps.forEach { markAppRemoved(it.id) }
        }

        if (item is LauncherItem.Widget) {
            if (item.builtin == null) onWidgetRemoved?.invoke(item.widgetId)
            // Remove all associated occupied slots
            pageItems.forEachIndexed { idx, it ->
                if (it is LauncherItem.Empty && it.isOccupiedBy == item.id) {
                    pageItems[idx] = LauncherItem.Empty()
                }
            }
        }
        
        pageItems[itemIndex] = LauncherItem.Empty()
        recalculateOccupiedSlots(pageItems)
        newPages[pageIndex] = pageItems
        pages = newPages
        savePages()
    }

    /** true אם הפריט עבר עמוד. */
    fun moveItemBetweenPages(fromPage: Int, fromIndex: Int, toPage: Int, toIndex: Int): Boolean {
        val newPages = pages.toMutableList()
        val fromPageItems = newPages[fromPage].toMutableList()
        val toPageItems = newPages[toPage].toMutableList()
        
        val itemFrom = fromPageItems[fromIndex]
        val itemTo = toPageItems[toIndex]
        
        // Prevention of overlapping widgets
        if (itemFrom is LauncherItem.Widget || itemTo is LauncherItem.Widget) {
            // Simple check: don't allow moving/swapping widgets across pages for now if it's complex, 
            // or just ensure we recalculate everything.
            // But if it's an occupied slot, we definitely shouldn't move there.
            if ((itemFrom is LauncherItem.Empty && itemFrom.isOccupiedBy != null) ||
                (itemTo is LauncherItem.Empty && itemTo.isOccupiedBy != null)) {
                return false
            }
        }

        fromPageItems[fromIndex] = itemTo
        toPageItems[toIndex] = itemFrom
        
        recalculateOccupiedSlots(fromPageItems)
        recalculateOccupiedSlots(toPageItems)
        if (!widgetsFit(fromPageItems) || !widgetsFit(toPageItems)) {
            // התאים הריקים משותפים עם הדפים הנוכחיים - מחזירים את הסימון שלהם
            recalculateOccupiedSlots(pages[fromPage].toMutableList())
            recalculateOccupiedSlots(pages[toPage].toMutableList())
            return false
        }
        
        newPages[fromPage] = fromPageItems
        newPages[toPage] = toPageItems
        pages = newPages
        savePages()
        return true
    }

    /**
     * מצב הזזה: מזיז את הפריט שב-[from] צעד אחד בכיוון ([dRow], [dCol]) ומחזיר
     * את המיקום החדש שלו, או null אם אין לאן.
     *
     * קודם כל חץ היה swap עם התא השכן בלבד: תא שווידג'ט תופס חסם את התנועה
     * בשקט (האייקון "נתקע" ליד ווידג'טים), וווידג'ט לא זז ימינה/למטה בכלל -
     * התא השכן שלו הוא תא שהוא עצמו תופס. עכשיו:
     * - פריט רגיל מדלג מעל ווידג'ט עד התא הפנוי (או הפריט) הבא באותו כיוון.
     * - ווידג'ט זז אם כל התאים שהוא יכסה במקום החדש פנויים (לא סופרים את
     *   התאים שהוא תופס עכשיו), ואם לא - מנסה צעד נוסף באותו כיוון.
     */
    fun moveItem(pageIndex: Int, from: Int, dRow: Int, dCol: Int): Int? {
        val current = pages.getOrNull(pageIndex) ?: return null
        // עותק עם תאים ריקים חדשים: recalculateOccupiedSlots משנה אותם במקום,
        // ונסיון שנכשל לא צריך ללכלך את העמוד שמוצג.
        val base = current.map { if (it is LauncherItem.Empty) it.copy(isOccupiedBy = null) else it }
        val item = base.getOrNull(from) ?: return null
        if (item is LauncherItem.Empty) return null
        val spanX = (item as? LauncherItem.Widget)?.spanX ?: 1
        val spanY = (item as? LauncherItem.Widget)?.spanY ?: 1
        var row = from / GRID_COLUMNS + dRow
        var col = from % GRID_COLUMNS + dCol
        while (row in 0..GRID_ROWS - spanY && col in 0..GRID_COLUMNS - spanX) {
            val target = row * GRID_COLUMNS + col
            val grid = base.map { if (it is LauncherItem.Empty) it.copy(isOccupiedBy = null) else it }.toMutableList()
            grid[from] = LauncherItem.Empty()
            recalculateOccupiedSlots(grid)
            val placed = if (spanX == 1 && spanY == 1) {
                when (val there = grid[target]) {
                    is LauncherItem.Empty -> if (there.isOccupiedBy == null) {
                        grid[target] = item
                        true
                    } else false
                    else -> {
                        grid[from] = there
                        grid[target] = item
                        true
                    }
                }
            } else {
                val free = (0 until spanY).all { y ->
                    (0 until spanX).all { x ->
                        val cell = grid.getOrNull(target + y * GRID_COLUMNS + x)
                        cell is LauncherItem.Empty && cell.isOccupiedBy == null
                    }
                }
                if (free) grid[target] = item
                free
            }
            if (placed) {
                recalculateOccupiedSlots(grid)
                if (widgetsFit(grid)) {
                    val newPages = pages.toMutableList()
                    newPages[pageIndex] = grid
                    pages = newPages
                    focusedIndex = target
                    savePages()
                    return target
                }
            }
            row += dRow
            col += dCol
        }
        return null
    }

    fun swapItems(pageIndex: Int, from: Int, to: Int) {
        val newPages = pages.toMutableList()
        val pageItems = newPages[pageIndex].toMutableList()
        
        val itemFrom = pageItems[from]
        val itemTo = pageItems[to]
        
        // Prevent putting something ON an occupied widget slot
        if ((itemTo is LauncherItem.Empty && itemTo.isOccupiedBy != null) ||
            (itemFrom is LauncherItem.Empty && itemFrom.isOccupiedBy != null)) {
            return
        }

        Collections.swap(pageItems, from, to)
        recalculateOccupiedSlots(pageItems)
        if (!widgetsFit(pageItems)) {
            recalculateOccupiedSlots(pages[pageIndex].toMutableList())
            return
        }
        newPages[pageIndex] = pageItems
        pages = newPages
        focusedIndex = to
        savePages()
    }

    fun addPage(atIndex: Int) {
        val newPages = pages.toMutableList()
        newPages.add(atIndex, List(16) { LauncherItem.Empty() })
        pages = newPages
        if (homePageIndex >= atIndex) homePageIndex++
        savePages()
    }

    fun removePage(index: Int) {
        if (pages.size > 1) {
            // כל אפליקציה שהייתה בעמוד (כולל בתוך תיקיות) צריכה להיחשב "הוסרה
            // במפורש", אחרת loadData() ייצור לה עמוד חדש בפעם הבאה שהוא רץ
            // (למשל אחרי הפעלה מחדש של המכשיר) - בדיוק כמו removeItem בודד.
            pages[index].forEach { item ->
                when (item) {
                    is LauncherItem.App -> markAppRemoved(item.id)
                    is LauncherItem.Folder -> item.apps.forEach { markAppRemoved(it.id) }
                    else -> {}
                }
            }
            pages[index].forEach { if (it is LauncherItem.Widget && it.builtin == null) onWidgetRemoved?.invoke(it.widgetId) }
            val newPages = pages.toMutableList()
            newPages.removeAt(index)
            pages = newPages
            // דף שנמחק לפני דף הבית מזיז את דף הבית אחד אחורה - קודם הבית "קפץ"
            // לדף שאחריו
            if (index < homePageIndex) homePageIndex--
            homePageIndex = homePageIndex.coerceIn(0, newPages.size - 1)
            savePages()
        }
    }

    /** מוחק את הפריסה השמורה (עמודים, תיקיות, ווידג'טים) וחוזר לסידור אלפביתי של האפליקציות. */
    fun resetLayout() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        homePageIndex = 0
        loadData()
    }
}
