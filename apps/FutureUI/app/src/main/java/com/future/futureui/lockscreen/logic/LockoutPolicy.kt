package com.future.futureui.lockscreen.logic

/**
 * כמה מחכים אחרי קוד שגוי. לוגיקה טהורה (בלי Android) - נבדקת ב-LockoutPolicyTest.
 *
 * 5 ניסיונות חופשיים, ואז:
 *  - טלפון שנמכר (ro.futureos.locked=1): 30 שנ', דקה, 5 דק', 15 דק', שעה, 4 שעות, 8 שעות,
 *    ומשם 24 שעות לכל ניסיון. קוד של 4 ספרות כבר לא נשבר בכמה שבועות של ניחוש ידני.
 *  - טלפון פיתוח: כמו קודם - 30 שנ' ואז הכפלה עד 15 דקות.
 * אין מחיקת נתונים אחרי N ניסיונות (בכוונה).
 *
 * עותק זהה: apps/FutureSystemUI/.../lockscreen/LockoutPolicy.kt (שתי האפליקציות לא תלויות זו בזו).
 */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5

    private const val SEC = 1_000L
    private const val MIN = 60 * SEC
    private const val HOUR = 60 * MIN

    /** טלפון שנמכר: ההשהיה אחרי הכישלון ה-5, ה-6, ... (האחרון חוזר על עצמו). */
    val ESCALATING_MS = longArrayOf(30 * SEC, 1 * MIN, 5 * MIN, 15 * MIN, 1 * HOUR, 4 * HOUR, 8 * HOUR, 24 * HOUR)

    private const val LEGACY_BASE_MS = 30 * SEC
    private const val LEGACY_MAX_MS = 15 * MIN
    private const val LEGACY_MAX_STEPS = 5

    /** ההשהיה אחרי [failedAttempts] כישלונות רצופים (כולל האחרון). 0 = עוד אין השהיה. */
    fun delayMs(failedAttempts: Int, escalate: Boolean): Long {
        if (failedAttempts < FREE_ATTEMPTS) return 0L
        val step = failedAttempts - FREE_ATTEMPTS
        return if (escalate) ESCALATING_MS[step.coerceAtMost(ESCALATING_MS.lastIndex)]
        else (LEGACY_BASE_MS shl step.coerceAtMost(LEGACY_MAX_STEPS)).coerceAtMost(LEGACY_MAX_MS)
    }

    /** ההשהיה הארוכה ביותר - גם התקרה לשעון קיר שהוזז אחורה. */
    fun maxDelayMs(escalate: Boolean): Long = if (escalate) ESCALATING_MS.last() else LEGACY_MAX_MS

    /**
     * שעון כפול: לפי שעון הקיר (עובר הפעלה מחדש, מוגבל ב-[maxMs] כדי ששעון שהוזז אחורה לא
     * יאריך לנצח) ולפי elapsedRealtime (באותה הפעלה; שעון שהוזז קדימה לא מקצר). הארוך מנצח.
     */
    fun remainingMs(untilWall: Long, nowWall: Long, untilElapsed: Long, nowElapsed: Long, maxMs: Long): Long {
        val byWall = (untilWall - nowWall).coerceIn(0L, maxMs)
        val byElapsed = if (untilElapsed > nowElapsed) (untilElapsed - nowElapsed).coerceAtMost(maxMs) else 0L
        return maxOf(byWall, byElapsed)
    }

    /** ספירה לאחור למסך הנעילה: "04:59", או "3:59:59" כשנשארה יותר משעה. */
    fun clock(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
        else "%02d:%02d".format(s / 60, s % 60)
    }

    /** "נסה שוב בעוד ...": שנייה/שתי שניות/N שניות, דקה/שתי דקות/N דקות, שעה/שעתיים/N שעות. */
    fun words(seconds: Int): String {
        fun unit(n: Int, one: String, two: String, many: String) = when (n) {
            1 -> one
            2 -> two
            else -> "$n $many"
        }
        val s = seconds.coerceAtLeast(0)
        return when {
            s >= 3600 -> unit((s + 3599) / 3600, "שעה", "שעתיים", "שעות")
            s >= 60 -> unit((s + 59) / 60, "דקה", "שתי דקות", "דקות")
            else -> unit(s, "שנייה", "שתי שניות", "שניות")
        }
    }
}
