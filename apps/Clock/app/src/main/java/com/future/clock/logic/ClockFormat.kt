package com.future.clock.logic

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** לוגיקת תצוגה טהורה של הטיימר, שעון העצר ושעון העולם (בלי Compose ובלי android.*). */
object ClockFormat {

    /** שעון עצר: MM:SS.cc (מאיות שנייה). דקות מעל 99 ממשיכות לגדול. */
    fun stopwatch(millis: Long): String {
        val totalCentis = millis.coerceAtLeast(0) / 10
        val minutes = totalCentis / 6000
        val seconds = (totalCentis / 100) % 60
        val centis = totalCentis % 100
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
    }

    /** הערך שמוקלד בטיימר (MMSS כמספר אחד) כ-MM:SS. */
    fun mmssText(mmss: Int): String = String.format(Locale.US, "%02d:%02d", mmss / 100, mmss % 100)

    /**
     * רגיסטר הזזה של 4 ספרות (MMSS): הספרה החדשה נכנסת מימין והשמאלית ביותר יוצאת.
     * שניות מעל 59 מותרות בזמן ההקלדה (00:90 = דקה וחצי), כי אחרת אי אפשר להקליד
     * 07:00 או 16:30: הספרות עוברות בדרך דרך 00:70 / 01:63.
     */
    fun typeTimerDigit(mmss: Int, digit: Int): Int = ((mmss * 10) + digit) % 10000

    /** אורך הטיימר במילישניות לפי MMSS (שניות מעל 59 נספרות כרגיל). */
    fun timerMillis(mmss: Int): Long = ((mmss / 100) * 60L + (mmss % 100)) * 1000L

    /** הזמן שנשאר בטיימר כ-MM:SS, מעוגל למעלה לשנייה (00:01 עד שהזמן נגמר באמת). */
    fun timerRemaining(remainingMillis: Long): String {
        val totalSeconds = (remainingMillis.coerceAtLeast(0) + 999) / 1000
        return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
    }

    /** כמה שניות שלמות עברו מאז שהטיימר התחיל (לא שלילי). */
    fun timerPassedSeconds(totalMillis: Long, remainingMillis: Long): Long =
        ((totalMillis - remainingMillis) / 1000).coerceAtLeast(0)

    /** הזמן בווידג'ט הטיימר: H:MM:SS משעה ומעלה, אחרת MM:SS (מעוגל למטה). */
    fun widgetTimeLeft(millis: Long): String {
        val total = (millis / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    /** -1 אתמול, 0 היום, 1 מחר: היום ב-[zone] ביחס ליום ב-[local] באותו רגע. */
    fun dayDelta(zone: ZoneId, nowMillis: Long, local: ZoneId): Int {
        val instant = Instant.ofEpochMilli(nowMillis)
        val there = instant.atZone(zone).toLocalDate()
        val here = instant.atZone(local).toLocalDate()
        return there.compareTo(here).coerceIn(-1, 1)
    }

    /** הפרש הדקות בין [zone] ל-[local] ברגע הזה (כולל שעון קיץ). */
    fun offsetDiffMinutes(zone: ZoneId, nowMillis: Long, local: ZoneId): Int {
        val instant = Instant.ofEpochMilli(nowMillis)
        return (zone.rules.getOffset(instant).totalSeconds - local.rules.getOffset(instant).totalSeconds) / 60
    }

    /** "+7" / "−5:30" - הסימן וההפרש בשעות; null כשאין הפרש. */
    fun offsetHoursText(diffMinutes: Int): String? {
        if (diffMinutes == 0) return null
        val sign = if (diffMinutes > 0) "+" else "−"
        val abs = kotlin.math.abs(diffMinutes)
        val hours = if (abs % 60 == 0) "${abs / 60}" else String.format(Locale.US, "%d:%02d", abs / 60, abs % 60)
        return sign + hours
    }

    /** גלגל שעה/דקות: מעבר מעבר לקצה חוזר לצד השני. */
    fun wrapInRange(v: Int, range: IntRange): Int = when {
        v > range.last -> range.first
        v < range.first -> range.last
        else -> v
    }
}
