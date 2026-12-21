package com.future.navigation.data.common

import com.future.sharednav.i18n.tr

/**
 * משך נסיעה לתצוגה: מתחת לשעה בדקות ("45 דק׳"), מעל שעה בשעות ודקות
 * ("שעה ו-12 דק׳", "שעתיים", "3 שעות ו-38 דק׳"). "218 דק׳" נשמע הרבה יותר
 * זמן ממה שזה, וקשה לחשב בראש.
 */
object DurationText {
    fun minutes(totalMinutes: Int): String {
        val m = totalMinutes.coerceAtLeast(0)
        if (m < 60) return tr("{0} דק׳", m)
        val hours = m / 60
        val rest = m % 60
        return when (hours) {
            1 -> if (rest == 0) tr("שעה") else tr("שעה ו-{0} דק׳", rest)
            2 -> if (rest == 0) tr("שעתיים") else tr("שעתיים ו-{0} דק׳", rest)
            else -> if (rest == 0) tr("{0} שעות", hours) else tr("{0} שעות ו-{1} דק׳", hours, rest)
        }
    }

    fun seconds(totalSeconds: Int): String = minutes(totalSeconds / 60)
    fun seconds(totalSeconds: Double): String = minutes((totalSeconds / 60).toInt())
}
