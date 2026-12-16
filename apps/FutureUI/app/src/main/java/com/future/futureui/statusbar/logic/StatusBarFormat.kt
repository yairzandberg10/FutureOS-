package com.future.futureui.statusbar.logic

import java.util.Locale

/** חישובי התצוגה של שורת המצב (סוללה, קליטה, שעון, שיחה) - בלי android.* כדי שייבדקו ב-JVM. */
object StatusBarFormat {

    /** אחוז הסוללה מה-broadcast, או null כשהערכים חסרים (אז נשאר הערך הקודם). */
    fun batteryPercent(level: Int, scale: Int): Int? = if (level >= 0 && scale > 0) level * 100 / scale else null

    /** מתחת לזה (כולל) הסוללה מוצגת באדום. */
    const val LOW_BATTERY_PERCENT = 15

    enum class BatteryTone { CHARGING, LOW, NORMAL }

    /** צבע המילוי: טעינה גוברת על סוללה חלשה. */
    fun batteryTone(percent: Int, charging: Boolean): BatteryTone = when {
        charging -> BatteryTone.CHARGING
        percent <= LOW_BATTERY_PERCENT -> BatteryTone.LOW
        else -> BatteryTone.NORMAL
    }

    /** רוחב המילוי (0..maxWidth) לפי האחוז; אחוז לא תקין לא יוצא מהגוף. */
    fun batteryFillWidth(maxWidth: Float, percent: Int): Float {
        val max = maxWidth.coerceAtLeast(0f)
        return (max * (percent / 100f)).coerceIn(0f, max)
    }

    /** רמת Wi-Fi של המערכת (0..maxLevel) לסולם של האייקון, 0..4. */
    fun wifiBars(level: Int, maxLevel: Int): Int = (level * 4 / maxLevel.coerceAtLeast(1)).coerceIn(0, 4)

    /** תבנית השעון בשורה: 24 שעות או 12 שעות בלי AM/PM. */
    fun clockPattern(use24Hour: Boolean): String = if (use24Hour) "HH:mm" else "h:mm"

    /** משך שיחה בגלולה: m:ss. */
    fun callDuration(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }
}
