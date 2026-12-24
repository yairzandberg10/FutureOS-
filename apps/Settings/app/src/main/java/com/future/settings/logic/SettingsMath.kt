package com.future.settings.logic

import java.text.SimpleDateFormat
import java.util.Locale

/** חישובי מיפוי של מסכי ההגדרות (עוצמה, בהירות, כיבוי מסך, סוללה, עדכון אבטחה) - בלי android.* כדי שייבדקו ב-JVM. */
object SettingsMath {

    /**
     * המחוון זז ב-5% לכל לחיצת חץ, אבל לזרם יש רק 7-15 דרגות. קודם השבר
     * נחתך עם toInt(): 5% לא הספיקו לעבור דרגה (ו-7/15*15 יוצא 6.9999), כך
     * שהגברה נתקעה במקום והנמכה דווקא עבדה. עכשיו מעגלים, וכל לחיצה שלא
     * הזיזה את הדרגה זזה דרגה אחת בכיוון הלחיצה.
     */
    fun volumeLevelFor(fraction: Float, max: Int, current: Int): Int {
        val rounded = kotlin.math.round(fraction * max).toInt().coerceIn(0, max)
        if (rounded != current) return rounded
        val currentFraction = current.toFloat() / max
        return when {
            fraction > currentFraction + 0.001f -> (current + 1).coerceAtMost(max)
            fraction < currentFraction - 0.001f -> (current - 1).coerceAtLeast(0)
            else -> current
        }
    }

    /** בהירות המערכת היא 0..255. */
    const val BRIGHTNESS_MAX = 255

    fun brightnessLevel(fraction: Float): Int = (fraction.coerceIn(0f, 1f) * BRIGHTNESS_MAX).toInt()

    fun brightnessFraction(level: Int): Float = level / BRIGHTNESS_MAX.toFloat()

    /** אחוז סוללה מה-broadcast; ערכים חסרים (-1) או scale לא תקין = 100. */
    fun batteryPercent(level: Int, scale: Int): Int = if (level >= 0 && scale > 0) (level * 100) / scale else 100

    val SCREEN_TIMEOUT_PRESETS = listOf(15000, 30000, 60000, 120000, 300000, 600000)

    /** שעות השינה הקבועות: מ-23:00 עד 07:00. */
    const val SLEEP_START_HOUR = 23
    const val SLEEP_END_HOUR = 7

    fun isSleepHour(hour: Int): Boolean = hour >= SLEEP_START_HOUR || hour < SLEEP_END_HOUR

    /** הלחיצה הבאה על "כיבוי מסך": הערך הבא ברשימה במעגל; ערך שאינו ברשימה מתנהג כמו 30 שניות. */
    fun nextScreenTimeout(current: Int, presets: List<Int> = SCREEN_TIMEOUT_PRESETS): Int {
        val currentIndex = presets.indexOf(current).let { if (it < 0) 1 else it }
        return presets[(currentIndex + 1) % presets.size]
    }

    enum class TimeoutUnit { SECONDS, ONE_MINUTE, MINUTES, HOURS }

    /** איך להציג משך כיבוי מסך: יחידה ומספר (המסך מתרגם ליחידה בעברית). */
    fun screenTimeoutParts(millis: Int): Pair<TimeoutUnit, Int> = when {
        millis < 60000 -> TimeoutUnit.SECONDS to millis / 1000
        millis < 120000 -> TimeoutUnit.ONE_MINUTE to 1
        millis < 3600000 -> TimeoutUnit.MINUTES to millis / 60000
        else -> TimeoutUnit.HOURS to millis / 3600000
    }

    /** "2026-03-05" -> "3.2026". ריק או null -> "לא ידוע". */
    fun formatPatch(patch: String?): String {
        if (patch.isNullOrBlank()) return "לא ידוע"
        val parts = patch.split('-')
        return if (parts.size >= 2) "${parts[1].trimStart('0')}.${parts[0]}" else patch
    }

    /** בן כמה ימים עדכון האבטחה, או null כשהתאריך לא מובן. */
    fun patchAgeDays(patch: String?, now: Long): Long? = runCatching {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch ?: return null) ?: return null
        (now - date.time) / (24L * 60 * 60 * 1000)
    }.getOrNull()
}
