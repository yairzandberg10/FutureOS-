package com.future.clock.ui

import com.future.sharednav.i18n.tr

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.future.sharednav.components.AnimatedScreenHost
import com.future.sharednav.components.EmptyState
import com.future.sharednav.components.FutureListItem
import com.future.sharednav.components.FutureMenuRow
import com.future.sharednav.components.FutureOptionsMenu
import com.future.sharednav.icons.FutureIcons
import com.future.sharednav.nav.onOptionsKeyPress
import com.future.sharednav.theme.FutureTheme
import com.future.sharednav.theme.FutureTypography
import com.future.sharednav.theme.readableAccentColor
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** [key] נשמר בהעדפות. הוא לא תלוי בשפת הממשק, בניגוד ל-[name] שמתורגם. */
data class CityClock(val name: String, val timezone: String, val key: String = timezone)

/** הערים שאפשר להוסיף. */
val WORLD_CITIES = listOf(
    CityClock(tr("ירושלים"), "Asia/Jerusalem"),
    CityClock(tr("לונדון"), "Europe/London"),
    CityClock(tr("פריז"), "Europe/Paris"),
    CityClock(tr("ברלין"), "Europe/Berlin"),
    CityClock(tr("רומא"), "Europe/Rome"),
    CityClock(tr("מדריד"), "Europe/Madrid"),
    CityClock(tr("אמסטרדם"), "Europe/Amsterdam"),
    CityClock(tr("אתונה"), "Europe/Athens"),
    CityClock(tr("איסטנבול"), "Europe/Istanbul"),
    CityClock(tr("מוסקבה"), "Europe/Moscow"),
    CityClock(tr("קייב"), "Europe/Kiev"),
    CityClock(tr("קהיר"), "Africa/Cairo"),
    CityClock(tr("יוהנסבורג"), "Africa/Johannesburg"),
    CityClock(tr("דובאי"), "Asia/Dubai"),
    CityClock(tr("מומבאי"), "Asia/Kolkata"),
    CityClock(tr("בנגקוק"), "Asia/Bangkok"),
    CityClock(tr("סינגפור"), "Asia/Singapore"),
    CityClock(tr("הונג קונג"), "Asia/Hong_Kong"),
    CityClock(tr("בייג'ינג"), "Asia/Shanghai"),
    CityClock(tr("סיאול"), "Asia/Seoul"),
    CityClock(tr("טוקיו"), "Asia/Tokyo"),
    CityClock(tr("סידני"), "Australia/Sydney"),
    CityClock(tr("מלבורן"), "Australia/Melbourne"),
    CityClock(tr("אוקלנד"), "Pacific/Auckland"),
    CityClock(tr("הונולולו"), "Pacific/Honolulu"),
    CityClock(tr("לוס אנג'לס"), "America/Los_Angeles"),
    CityClock(tr("דנוור"), "America/Denver"),
    CityClock(tr("שיקגו"), "America/Chicago"),
    CityClock(tr("ניו יורק"), "America/New_York"),
    CityClock(tr("מיאמי"), "America/New_York", key = "America/New_York#Miami"),
    CityClock(tr("טורונטו"), "America/Toronto"),
    CityClock(tr("מקסיקו סיטי"), "America/Mexico_City"),
    CityClock(tr("בואנוס איירס"), "America/Argentina/Buenos_Aires"),
    CityClock(tr("סאו פאולו"), "America/Sao_Paulo"),
)

private val DEFAULT_CITY_KEYS = listOf("Asia/Jerusalem", "Europe/London", "America/New_York", "Asia/Tokyo")

/**
 * הערים מתוך הערך השמור. פעם נשמר השם המתורגם, ולכן אחרי החלפת שפה אף עיר לא
 * נמצאה והרשימה התרוקנה. שמות ישנים עדיין מזוהים בשפה הנוכחית, ואם אף אחד מהם
 * לא זוהה חוזרים לברירת המחדל. רשימה שהמשתמש רוקן נשארת ריקה.
 */
internal fun resolveCities(stored: String?): List<CityClock> {
    fun find(id: String) = WORLD_CITIES.firstOrNull { it.key == id } ?: WORLD_CITIES.firstOrNull { it.name == id }
    val ids = stored?.split('|')?.filter { it.isNotBlank() } ?: DEFAULT_CITY_KEYS
    val found = ids.mapNotNull(::find).distinct()
    return if (found.isEmpty() && ids.isNotEmpty()) DEFAULT_CITY_KEYS.mapNotNull(::find) else found
}

/** הערים שבחר המשתמש, בסדר שלו. */
private object WorldClockStore {
    private const val PREFS = "world_clock"
    private const val KEY = "cities"

    fun load(context: Context): List<CityClock> {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        val cities = resolveCities(stored)
        // רשימה ישנה (שמות) נשמרת מחדש כמפתחות, לפני שהשפה תוחלף.
        if (stored != null && stored != encode(cities)) save(context, cities)
        return cities
    }

    fun save(context: Context, cities: List<CityClock>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, encode(cities)).apply()
    }

    private fun encode(cities: List<CityClock>): String = cities.joinToString("|") { it.key }
}

/**
 * שעון עולמי: רשימה של ערים ששומרת את עצמה. חצים עוברים בין הערים (והרשימה
 * גוללת), מקש התפריט - הוסף עיר / מחק את העיר הממוקדת. ההוספה היא רשימת
 * ערים משלה; BACK חוזר ממנה.
 */
@Composable
fun WorldClockScreen(theme: FutureTheme, onBack: () -> Unit) {
    val context = LocalContext.current
    var cities by remember { mutableStateOf(WorldClockStore.load(context)) }
    var focusedIndex by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - now % 1000)
        }
    }

    fun persist(list: List<CityClock>) {
        cities = list
        WorldClockStore.save(context, list)
    }

    onOptionsKeyPress { if (!picking) menuOpen = !menuOpen }
    BackHandler(enabled = picking) { picking = false }

    CompositionLocalProvider(LocalLayoutDirection provides com.future.sharednav.i18n.Tr.layoutDirection) {
        AnimatedScreenHost(targetState = picking, depthOf = { if (it) 1 else 0 }) { showPicker ->
            if (showPicker) {
                CityPicker(
                    theme = theme,
                    exclude = cities,
                    onPick = { city ->
                        persist(cities + city)
                        focusedIndex = cities.lastIndex
                        picking = false
                    },
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ToolsHeader(title = tr("שעון עולמי"), theme = theme)
                        if (cities.isEmpty()) {
                            EmptyState(
                                icon = FutureIcons.Public,
                                title = tr("אין שעונים"),
                                subtitle = tr("לחץ על מקש התפריט כדי להוסיף"),
                                textColor = theme.textColor,
                            )
                        } else {
                            val listState = rememberLazyListState()
                            val requesters = remember(cities.size) { List(cities.size) { FocusRequester() } }
                            LaunchedEffect(cities.size) {
                                val target = focusedIndex.coerceIn(0, cities.lastIndex)
                                runCatching { requesters[target].requestFocus() }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                itemsIndexed(cities, key = { _, c -> c.name }) { index, city ->
                                    CityClockRow(
                                        city = city,
                                        now = now,
                                        theme = theme,
                                        focusRequester = requesters[index],
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) focusedIndex = index },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (menuOpen) {
        FutureOptionsMenu(theme = theme, onDismissRequest = { menuOpen = false }, header = tr("שעון עולמי")) {
            FutureMenuRow(tr("הוסף עיר"), FutureIcons.Add, theme, {
                menuOpen = false
                picking = true
            })
            cities.getOrNull(focusedIndex)?.let { city ->
                FutureMenuRow("מחק את ${city.name}", FutureIcons.Delete, theme, {
                    menuOpen = false
                    persist(cities - city)
                    focusedIndex = (focusedIndex - 1).coerceAtLeast(0)
                }, destructive = true)
            }
        }
    }
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** "היום · +7 שע׳" - היום ביחס למקומי, והפרש השעות. */
private fun relativeLabel(zone: ZoneId, now: Long): String {
    val local = ZoneId.systemDefault()
    val day = when (com.future.clock.logic.ClockFormat.dayDelta(zone, now, local)) {
        0 -> "היום"
        1 -> tr("מחר")
        else -> tr("אתמול")
    }
    val offset = com.future.clock.logic.ClockFormat.offsetHoursText(
        com.future.clock.logic.ClockFormat.offsetDiffMinutes(zone, now, local)
    ) ?: return tr("{0} · אותה שעה", day)
    return tr("{0} · {1}{2} שע׳", day, offset.take(1), offset.drop(1))
}

@Composable
private fun CityClockRow(city: CityClock, now: Long, theme: FutureTheme, focusRequester: FocusRequester, modifier: Modifier = Modifier) {
    val zone = remember(city.timezone) { ZoneId.of(city.timezone) }
    FutureListItem(
        title = city.name,
        summary = relativeLabel(zone, now),
        theme = theme,
        onClick = {},
        focusRequester = focusRequester,
        modifier = modifier,
        trailing = {
            Text(
                ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone).format(TIME_FORMAT),
                color = theme.readableAccentColor,
                fontSize = FutureTypography.headline,
                fontWeight = FutureTypography.weightLight,
                fontFamily = FutureTypography.monoFamily,
            )
        },
    )
}

@Composable
private fun CityPicker(theme: FutureTheme, exclude: List<CityClock>, onPick: (CityClock) -> Unit) {
    val options = remember(exclude) { WORLD_CITIES.filter { it !in exclude } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // ניסיון חוזר: בקשה לפני שהרכיב מחובר נכשלת, ובלי זה המסך נפתח בלי פוקוס.
        repeat(6) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    val now = remember { System.currentTimeMillis() }
    Column(modifier = Modifier.fillMaxSize().background(theme.backgroundColor)) {
        ToolsHeader(title = tr("הוסף עיר"), theme = theme)
        // CLK-22: כל הערים כבר נוספו - מסבירים במקום מסך ריק.
        if (options.isEmpty()) {
            EmptyState(
                icon = FutureIcons.Public,
                title = "כל הערים כבר נוספו",
                subtitle = "אפשר למחוק עיר מהרשימה ולהוסיף אחרת",
                textColor = theme.textColor,
            )
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            itemsIndexed(options, key = { _, c -> c.name }) { index, city ->
                FutureListItem(
                    title = city.name,
                    summary = relativeLabel(ZoneId.of(city.timezone), now),
                    theme = theme,
                    onClick = { onPick(city) },
                    focusRequester = if (index == 0) first else null,
                )
            }
        }
    }
}
