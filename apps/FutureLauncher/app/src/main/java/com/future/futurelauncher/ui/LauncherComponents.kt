package com.future.futurelauncher.ui

import androidx.compose.runtime.remember

import androidx.compose.ui.layout.boundsInWindow

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Spacer
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.getValue
import android.content.pm.ResolveInfo
import androidx.compose.material3.Icon

import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.FutureShapes
import android.appwidget.AppWidgetHost
import android.content.pm.PackageManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.layout.onSizeChanged
import androidx.core.graphics.drawable.toBitmap
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.icons.FutureIcons

/**
 * מטמון גלובלי לאייקוני אפליקציות - לא תלוי ב-composition של דף ספציפי ב-
 * HorizontalPager. בלי זה, כל פעם שדף יוצא מתחום התצוגה של ה-Pager ונכנס
 * שוב, כל 16 האייקונים שבו נטענים מהדיסק מחדש (loadIcon+toBitmap, פעולה
 * יקרה יחסית), מה שגרם לתחושת "תקיעה" בדיוק ברגע המעבר בין דפים.
 */
internal object AppIconCache {
    // ConcurrentHashMap: האייקונים נטענים ב-Dispatchers.IO (rememberAppIcon,
    // ו-preload מתוך LauncherViewModel.loadData) ונקראים מה-main thread.
    private const val MAX_ICON_PX = 256
    // תקרה למטמון: בלי זה כל אפליקציה מותקנת השאירה אייקון של 256px לנצח
    private const val MAX_ENTRIES = 200
    private val cache = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

    /**
     * המפתח הוא החבילה וה-Activity, ולא החבילה לבד: לאפליקציה עם כמה כניסות
     * (שעון עצר/טיימר של "שעון" כ-activity-alias) יש אייקון לכל כניסה.
     */
    fun keyOf(resolveInfo: ResolveInfo): String =
        "${resolveInfo.activityInfo.packageName}/${resolveInfo.activityInfo.name}"

    fun peek(resolveInfo: ResolveInfo): ImageBitmap? = cache[keyOf(resolveInfo)]

    /** טוען (אם צריך) ומחזיר - חוסם, לקרוא רק מ-thread רקע. */
    fun load(pm: PackageManager, resolveInfo: ResolveInfo): ImageBitmap {
        val key = keyOf(resolveInfo)
        cache[key]?.let { return it }
        // גודל קבוע: אפליקציה זרה יכולה להצהיר על אייקון בגודל עצום, ו-toBitmap() בגודל
        // המקורי מפיל את מסך הבית מחוסר זיכרון (בכל פתיחה - כלומר מסך בית שלא עולה)
        val icon = resolveInfo.loadIcon(pm)
        val side = maxOf(icon.intrinsicWidth, icon.intrinsicHeight).coerceIn(1, MAX_ICON_PX)
        return icon.toBitmap(side, side).asImageBitmap().also {
            cache[key] = it
            while (cache.size > MAX_ENTRIES) {
                val old = cache.keys.firstOrNull() ?: break
                cache.remove(old)
            }
        }
    }

    fun evict(packageName: String) {
        cache.keys.removeAll { it.startsWith("$packageName/") }
    }
}

/**
 * האייקון של אפליקציה, בלי לחסום את ה-main thread. קודם loadIcon+toBitmap
 * רץ בתוך ה-composition עצמו: בפתיחה הראשונה של הלאנצ'ר (אחרי אתחול או
 * אחרי שהתהליך נהרג) כל האייקונים בדף פוענחו ברצף בפריים הראשון, ומסך הבית
 * הופיע באיחור. עכשיו אייקון שכבר במטמון מוצג מיד, ואחר נטען ברקע ומופיע
 * כשהוא מוכן. LauncherViewModel טוען מראש את כולם יחד עם רשימת האפליקציות,
 * כך שבפועל גם בפתיחה הראשונה הם כבר שם.
 *
 * המצב נשמר ב-remember עם מפתח האפליקציה. קודם הוא היה ב-produceState, שבו
 * רק ה-producer מתחיל מחדש כשהמפתח משתנה והערך נשאר: משבצת שעברה מאפליקציה
 * A ל-B (סידור, הסרה, מעבר דף ב-HorizontalPager) המשיכה להציג את האייקון של
 * A, כי הוא לא null ולכן האייקון של B לא נטען אף פעם.
 */
@Composable
internal fun rememberAppIcon(resolveInfo: ResolveInfo, pm: PackageManager): ImageBitmap? {
    val key = AppIconCache.keyOf(resolveInfo)
    val icon = remember(key) { mutableStateOf(AppIconCache.peek(resolveInfo)) }
    LaunchedEffect(key) {
        if (icon.value == null) {
            icon.value = withContext(Dispatchers.IO) {
                runCatching { AppIconCache.load(pm, resolveInfo) }.getOrNull()
            }
        }
    }
    return icon.value
}

/**
 * מפנה מהמטמון את האייקון של חבילה שהוסרה/הוחלפה, כדי שאייקון "ישן" לא
 * ימשיך להיראות מותקן אחרי שהאפליקציה כבר לא קיימת (ראו fix מס' 4).
 */
fun evictAppIconCache(packageName: String) {
    AppIconCache.evict(packageName)
}

/**
 * מסך הבית תמיד יושב מעל טפט - תמונה שרירותית, לא רקע אחיד של האפליקציה -
 * אז הטקסט והאייקונים שלו חייבים להישאר לבנים קבועים (עם צל לקריאות) בלי
 * קשר למצב כהה/בהיר שנבחר בהגדרות. אחרת בחירת מצב בהיר הופכת את כל הכיתוב
 * למסך הבית לשחור על גבי תמונה - בלתי קריא לגמרי. צבע ההדגשה (theme.accentColor)
 * כן ממשיך לעקוב אחרי הבחירה בהגדרות, כי הוא בחירה מכוונת ולא טקסט רקע.
 */
internal val OnWallpaperColor = Color.White
private val OnWallpaperShadow = Shadow(color = Color.Black.copy(alpha = 0.7f), offset = Offset(1f, 1f), blurRadius = 2f)

@Composable
fun FixedLauncherGrid(
    items: List<LauncherItem>,
    modifier: Modifier = Modifier,
    columns: Int = 4,
    rows: Int = 4,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(0.dp),
    itemContent: @Composable (index: Int, item: LauncherItem) -> Unit
) {
    Layout(
        content = {
            items.forEachIndexed { index, item ->
                if (item is LauncherItem.Empty && item.isOccupiedBy != null) return@forEachIndexed
                // המצב של כל פריט קשור לפריט עצמו ולא למיקום במסך - אחרת בהזזה
                // השם עובר למשבצת החדשה והמצב (האייקון) נשאר מאחור.
                key(item.id) { itemContent(index, item) }
            }
        },
        modifier = modifier
    ) { measurables, constraints ->
        val spacingX = horizontalArrangement.spacing.roundToPx()
        val requestedSpacingY = verticalArrangement.spacing.roundToPx()
        
        val paddingTop = contentPadding.calculateTopPadding().roundToPx()
        val paddingStart = contentPadding.calculateStartPadding(layoutDirection).roundToPx()

        val totalWidth = constraints.maxWidth
        val cellWidth = (totalWidth - paddingStart - contentPadding.calculateEndPadding(layoutDirection).roundToPx() - spacingX * (columns - 1)) / columns

        // Dynamic cell height based on the items' natural size in the original layout
        // (+2dp מהמקור בשביל האייקונים שהוגדלו ב-4dp)
        val isEditMode = requestedSpacingY < 10.dp.roundToPx() // Heuristic to detect edit mode parameters
        val cellHeight = (if (isEditMode) 72.dp else 80.dp).roundToPx()
        // מסך נמוך (320dpi): ארבע שורות ברווח המלא לא נכנסות, והשורה התחתונה נדחקה
        // מתחת לאזור. מקטינים את הרווח בין השורות כדי שהכל ייכנס.
        val spaceForGaps = constraints.maxHeight - paddingTop - contentPadding.calculateBottomPadding().roundToPx() - cellHeight * rows
        val spacingY = if (constraints.hasBoundedHeight && rows > 1) {
            minOf(requestedSpacingY, maxOf(0, spaceForGaps / (rows - 1)))
        } else requestedSpacingY

        var measurableIndex = 0
        val placeables = items.mapIndexedNotNull { index, item ->
            if (item is LauncherItem.Empty && item.isOccupiedBy != null) return@mapIndexedNotNull null

            val spanX = if (item is LauncherItem.Widget) item.spanX else 1
            val spanY = if (item is LauncherItem.Widget) item.spanY else 1

            val itemWidth = cellWidth * spanX + spacingX * (spanX - 1)
            val itemHeight = cellHeight * spanY + spacingY * (spanY - 1)

            val placeable = measurables[measurableIndex++].measure(
                Constraints(maxWidth = itemWidth, maxHeight = itemHeight)
            )

            val row = index / columns
            val col = index % columns
            val x = paddingStart + col * (cellWidth + spacingX)
            val y = paddingTop + row * (cellHeight + spacingY)

            Triple(placeable, x, y)
        }

        layout(totalWidth, constraints.maxHeight) {
            placeables.forEach { (placeable, x, y) ->
                placeable.placeRelative(x, y)
            }
        }
    }
}

@Composable
fun ItemPanel(
    item: LauncherItem,
    pm: PackageManager,
    isEditMode: Boolean,
    isFocused: Boolean,
    isMoving: Boolean = false,
    appWidgetHost: AppWidgetHost? = null,
    theme: FutureTheme = FutureTheme(),
    /** גודל האייקון מהגדרות הלאנצ'ר: 0 קטן, 1 רגיל, 2 גדול. */
    iconSizeStep: Int = 1,
    showLabel: Boolean = true,
    largeLabel: Boolean = false,
) {
    val baseIcon = when (iconSizeStep) { 0 -> 44.dp; 2 -> 58.dp; else -> 52.dp }
    val iconSize = if (isEditMode) baseIcon - 8.dp else baseIcon
    // ווידג'ט הוא משטח גדול - הגדלה של 15% הייתה מוציאה אותו מהמסך ומעל שכניו.
    val focusScale = if (item is LauncherItem.Widget) 1.03f else 1.15f
    // עם הסמן המשותף רק האייקון גדל, בתוך התא - 15% היו נחתכים בקצה התא
    // (ה-clip של העמודה) ונגעו במסגרת. 8% נשארים בתוך התא.
    val glideIconScale = 1.08f
    // האייקון "קופץ" לפוקוס בקפיץ lift (overshoot קטן) במקום קפיץ ברירת המחדל,
    // והמסגרת נצבעת פנימה במקום להופיע בבת אחת.
    // Elastic Focus: מחוץ למצב עריכה המסגרת של הפוקוס היא הסמן המשותף של
    // המסך, שמחליק ונמתח מאייקון לאייקון (ר' FocusGlide). האייקון עצמו "קופץ"
    // בתוך התא, כך שהוא לא חורג מהסמן.
    val glide = com.future.sharednav.focus.LocalFocusGlide.current?.takeIf { !isEditMode }
    val glideId = remember { Any() }
    if (glide != null) {
        androidx.compose.runtime.DisposableEffect(glide, isFocused) { onDispose { glide.release(glideId) } }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val glideStyle = remember(theme.accentColor, density, item is LauncherItem.Widget) {
        with(density) {
            // פוקוס של מערכת העיצוב: מילוי 14% בצבע ההדגשה + מסגרת. הסמן מקיף את
            // התא במרווח (outset) - קודם הוא נצמד לתא, והאייקון שגדל נגע בו, כך
            // שהפוקוס במסך הבית נראה קטן וקשה לזיהוי על טפט.
            com.future.sharednav.focus.FocusGlideStyle(
                fill = theme.accentColor.copy(alpha = 0.14f),
                ring = theme.accentColor,
                cornerRadiusPx = ((if (item is LauncherItem.Widget) FutureShapes.radiusXl else FutureShapes.radiusMd) + 4.dp).toPx(),
                ringWidthPx = 3.dp.toPx(),
                outsetPx = (if (item is LauncherItem.Widget) 2.dp else 4.dp).toPx(),
            )
        }
    }
    val scale by animateFloatAsState(
        when {
            isMoving -> focusScale
            isFocused -> if (glide != null && item !is LauncherItem.Widget) glideIconScale else focusScale
            else -> 1f
        },
        com.future.sharednav.theme.FutureMotion.Springs.lift(),
        label = "itemScale",
    )
    val borderColor by androidx.compose.animation.animateColorAsState(
        when {
            isMoving -> theme.dangerColor
            isFocused && glide == null -> theme.accentColor
            else -> if (item is LauncherItem.Empty && isEditMode) OnWallpaperColor.copy(alpha = 0.05f) else Color.Transparent
        },
        com.future.sharednav.theme.FutureMotion.focusColorSpec,
        label = "itemBorder",
    )
    // נחיתה: כשחוזרים מאפליקציה שנפתחה מהאייקון הזה, הוא קופץ וחוזר (LaunchMotion).
    // תא ריק שמקבל פוקוס מופיע בדעיכה ולא בהבזק.
    val itemAlpha by com.future.sharednav.focus.animateFocusFloat(
        isFocused,
        if (isMoving) 0.7f else 1f,
        if (isMoving) 0.7f else if (item is LauncherItem.Empty && !isEditMode) 0f else 1f,
    )
    val land = remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(LaunchMotion.landTick) {
        if (isFocused && LaunchMotion.landTick > 0) {
            land.snapTo(1.3f)
            land.animateTo(1f, com.future.sharednav.theme.FutureMotion.Springs.lift())
        }
    }

    Column(
        modifier = Modifier
            .then(if (item is LauncherItem.Widget) Modifier.fillMaxSize() else Modifier.fillMaxWidth().wrapContentHeight())
            .then(
                if (glide != null && isFocused && !isMoving) {
                    Modifier.onGloballyPositioned { glide.report(glideId, it, glideStyle) }
                } else Modifier
            )
            .graphicsLayer {
                // עם הסמן - התא לא גדל (רק האייקון שבתוכו); בלעדיו - כמו קודם
                val cellScale = if (glide != null && !isMoving) 1f else scale * land.value
                scaleX = cellScale
                scaleY = cellScale
                // תא ריק שמקבל פוקוס חייב להיראות (הנקודה הקטנה), אחרת אין שום
                // אינדיקציה חזותית שהפוקוס בכלל נמצא שם.
                alpha = itemAlpha
            }
            .clip(if (item is LauncherItem.Widget) FutureShapes.xl else FutureShapes.md)
            .border(
                width = if (item is LauncherItem.Empty && isEditMode) 1.dp else 2.5.dp,
                color = borderColor,
                shape = if (item is LauncherItem.Widget) FutureShapes.xl else FutureShapes.md
            )
            .padding(if (item is LauncherItem.Widget) 2.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .then(
                    if (item is LauncherItem.Widget) {
                        Modifier.weight(1f).fillMaxWidth()
                    } else {
                        Modifier.size(iconSize)
                    }
                )
                .then(
                    if (glide != null && !isMoving && item !is LauncherItem.Widget) {
                        Modifier.graphicsLayer {
                            val s = scale * land.value
                            scaleX = s
                            scaleY = s
                        }
                    } else Modifier
                )
                // האייקון הממוקד מדווח איפה הוא - משם האפליקציה תיפתח (Icon Bloom)
                .then(
                    if (isFocused && (item !is LauncherItem.Widget || item.builtin != null)) {
                        Modifier.onGloballyPositioned { LaunchMotion.updateFocusedIcon(it.boundsInWindow()) }
                    } else Modifier
                )
                .clip(if (item is LauncherItem.Widget) FutureShapes.xl else RoundedCornerShape(percent = 28))
                .background(if (item is LauncherItem.Empty || item is LauncherItem.Widget) Color.Transparent else OnWallpaperColor.copy(alpha = 0.05f))
        ) {
            when (item) {
                is LauncherItem.App -> {
                    val icon = rememberAppIcon(item.resolveInfo, pm)
                    if (icon != null) {
                        Image(bitmap = icon, contentDescription = null, modifier = Modifier.fillMaxSize())
                    }
                }
                is LauncherItem.Folder -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.padding(4.dp).fillMaxSize(),
                        userScrollEnabled = false
                    ) {
                        items(minOf(item.apps.size, 4)) { index ->
                            val app = item.apps[index]
                            val icon = rememberAppIcon(app.resolveInfo, pm)
                            if (icon != null) {
                                Image(
                                    bitmap = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp).clip(RoundedCornerShape(percent = 28))
                                )
                            } else {
                                Spacer(Modifier.size(16.dp))
                            }
                        }
                    }
                }
                is LauncherItem.Widget -> {
                    val builtinKind = item.builtinKind
                    if (builtinKind != null) {
                        BuiltinWidgetContent(builtinKind, item.spanX, item.spanY, theme)
                    } else if (item.builtin != null) {
                        // סוג מובנה לא מוכר - לא מנסים createView עם widgetId=-1
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(FutureIcons.Widgets, contentDescription = null, tint = OnWallpaperColor.copy(alpha = 0.6f), modifier = Modifier.size(24.dp))
                        }
                    } else if (appWidgetHost != null) {
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        AndroidView(
                            factory = { ctx ->
                                val info = android.appwidget.AppWidgetManager.getInstance(ctx).getAppWidgetInfo(item.widgetId)
                                appWidgetHost.createView(ctx, item.widgetId, info).apply {
                                    setPadding(0, 0, 0, 0)
                                    // אין מגע: הלאנצ'ר מנווט בין הפריטים בעצמו ו-OK מפעיל את
                                    // הווידג'ט (WidgetViews.activate). בלי החסימה, כפתור או
                                    // רשימה בתוך ה-RemoteViews לקחו את הפוקוס כשהווידג'ט נטען,
                                    // והחצים נבלעו בתוכו - הפוקוס "נתקע" ולא זז לאף כיוון.
                                    isFocusable = false
                                    isFocusableInTouchMode = false
                                    descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                    WidgetViews.register(item.widgetId, this)
                                }
                            },
                            update = { _ -> },
                            onRelease = { WidgetViews.unregister(item.widgetId, it) },
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { size ->
                                    // בלי זה הספק לא יודע באיזה גודל הוא מוצג, ומצייר את
                                    // הפריסה הקטנה ביותר שלו גם בתא 4x2.
                                    val w = with(density) { size.width.toDp().value.toInt() }
                                    val h = with(density) { size.height.toDp().value.toInt() }
                                    if (w > 0 && h > 0) WidgetViews.updateSize(item.widgetId, w, h)
                                }
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(FutureIcons.Widgets, contentDescription = null, tint = OnWallpaperColor.copy(alpha = 0.6f), modifier = Modifier.size(24.dp))
                        }
                    }
                }
                is LauncherItem.Empty -> {
                    if (isEditMode) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = "+", color = OnWallpaperColor.copy(alpha = 0.2f), fontSize = FutureTypography.screenTitle)
                        }
                    } else if (isFocused) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(modifier = Modifier.size(6.dp).clip(FutureShapes.pill).background(OnWallpaperColor.copy(alpha = 0.5f)))
                        }
                    }
                }
            }
        }
        if ((item !is LauncherItem.Widget || isEditMode) && (showLabel || isEditMode)) {
            Spacer(modifier = Modifier.height(6.dp))
            // L7: שם ארוך ("ניווט ותחבורה") נגלל כשהאייקון ממוקד - MarqueeText של
            // הספרייה המשותפת. בלי פוקוס הוא נחתך עם "..." כמו קודם.
            com.future.sharednav.components.MarqueeText(
                text = if (item is LauncherItem.Empty) "" else (item.customLabel ?: item.label),
                color = OnWallpaperColor,
                isFocused = isFocused,
                style = MaterialTheme.typography.labelSmall.copy(
                    shadow = OnWallpaperShadow,
                    textAlign = TextAlign.Center,
                    fontSize = if (largeLabel) FutureTypography.summary else FutureTypography.caption,
                ),
            )
        }
    }
}

@Composable
fun EditModeButton(label: String, icon: ImageVector, isSelected: Boolean, theme: FutureTheme = FutureTheme(), onClick: () -> Unit) {
    val bgColor by animateColorAsState(if (isSelected) theme.accentColor.copy(alpha = 0.3f) else Color.Transparent)
    val borderAlpha by animateFloatAsState(if (isSelected) 0.6f else 0.05f)
    val scale by animateFloatAsState(if (isSelected) 1.05f else 1f)
    val fgColor = if (isSelected) theme.accentColor else OnWallpaperColor

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            shape = FutureShapes.md,
            color = bgColor,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, OnWallpaperColor.copy(alpha = borderAlpha)),
            onClick = onClick
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = fgColor,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = fgColor,
            fontSize = FutureTypography.caption,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            style = MaterialTheme.typography.labelSmall.copy(
                shadow = Shadow(color = Color.Black, offset = Offset(0.5f, 0.5f), blurRadius = 1f)
            )
        )
    }
}


/**
 * ה-AppWidgetHostView החיים לפי widgetId - כדי ש-OK על ווידג'ט ממוקד יפעיל
 * אותו (אין מגע במכשיר), ושהגודל האמיתי שלו יגיע לספק.
 */
object WidgetViews {
    private val views = HashMap<Int, java.lang.ref.WeakReference<android.appwidget.AppWidgetHostView>>()

    fun register(widgetId: Int, view: android.appwidget.AppWidgetHostView) {
        views[widgetId] = java.lang.ref.WeakReference(view)
    }

    fun unregister(widgetId: Int, view: android.view.View) {
        if (views[widgetId]?.get() === view) views.remove(widgetId)
    }

    @Suppress("DEPRECATION")
    fun updateSize(widgetId: Int, widthDp: Int, heightDp: Int) {
        val view = views[widgetId]?.get() ?: return
        runCatching {
            // רשימת הגדלים (API 31) - ממנה RemoteViews רספונסיבי בוחר פריסה
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                view.updateAppWidgetSize(android.os.Bundle(), listOf(android.util.SizeF(widthDp.toFloat(), heightDp.toFloat())))
            } else {
                view.updateAppWidgetSize(android.os.Bundle(), widthDp, heightDp, widthDp, heightDp)
            }
        }
    }

    /** לוחץ על הצאצא הלחיץ הראשון (בסדר קריאה), או על הווידג'ט כולו. */
    fun activate(widgetId: Int): Boolean {
        val root = views[widgetId]?.get() ?: return false
        fun find(v: android.view.View): android.view.View? {
            if (v.isClickable && v.isEnabled && v !== root) return v
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            }
            return null
        }
        val target = find(root) ?: root
        return target.performClick()
    }
}
