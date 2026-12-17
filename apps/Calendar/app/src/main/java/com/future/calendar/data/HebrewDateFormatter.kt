package com.future.calendar.data

import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** תאריך עברי אמיתי דרך android.icu (מובנה באנדרואיד, לא ספריה חיצונית). */
object HebrewDateFormatter {
    private val HEBREW_LOCALE = Locale.forLanguageTag("he-u-ca-hebrew-nu-hebr")

    fun format(date: LocalDate): String {
        return try {
            val javaDate = Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant())
            val fmt = android.icu.text.DateFormat.getDateInstance(android.icu.text.DateFormat.LONG, HEBREW_LOCALE)
            fmt.format(javaDate)
        } catch (e: Exception) {
            ""
        }
    }

    /** רק שם החודש העברי + שנה, לכותרת תצוגת חודש/שנה. */
    fun formatMonthYear(date: LocalDate): String {
        return try {
            val javaDate = Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant())
            val fmt = android.icu.text.SimpleDateFormat("MMMM yyyy", HEBREW_LOCALE)
            fmt.format(javaDate)
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * יום החודש העברי הגולמי (מספר, לא מחרוזת מפורמטת) - כדי שאפשר יהיה להעביר
     * אותו ל-HebrewNumerals.toHebrew ולקבל ספרור באותיות (למשל ט״ו) בתאי לוח
     * השנה, ולא רק כתת-כותרת מפורמטת מראש כמו format()/formatMonthYear().
     */
    fun hebrewDayOfMonth(date: LocalDate): Int {
        return try {
            val javaDate = Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant())
            // לוח ICU אחד לכל thread (לא חדש בכל תא ברשת החודש) - ר' IcuCache.
            val cal = IcuCache.hebrewCalendar()
            cal.time = javaDate
            cal.get(android.icu.util.Calendar.DAY_OF_MONTH)
        } catch (e: Exception) {
            date.dayOfMonth
        }
    }
}

/**
 * אובייקטי ICU שמורים לכל thread: יצירת Calendar/SimpleDateFormat של ICU יקרה,
 * והם נקראו לכל תא בכל רינדור של הרשת. אזור הזמן מתעדכן אם השתנה בינתיים,
 * כך שהתוצאה זהה ליצירה חדשה בכל קריאה.
 */
internal object IcuCache {
    private val HEBREW_ULOCALE = android.icu.util.ULocale.forLanguageTag("he-u-ca-hebrew")
    private val HEBREW_NAMES = Locale.forLanguageTag("he-u-ca-hebrew-nu-hebr")

    private val calendar = object : ThreadLocal<android.icu.util.Calendar>() {
        override fun initialValue(): android.icu.util.Calendar = android.icu.util.Calendar.getInstance(HEBREW_ULOCALE)
    }
    private val monthName = object : ThreadLocal<android.icu.text.SimpleDateFormat>() {
        override fun initialValue(): android.icu.text.SimpleDateFormat = android.icu.text.SimpleDateFormat("MMMM", HEBREW_NAMES)
    }

    /** לוח עברי של ICU באזור הזמן הנוכחי. לשימוש מיידי בלבד (לא לשמור בין קריאות). */
    fun hebrewCalendar(): android.icu.util.Calendar {
        val cal = calendar.get()!!
        val tz = java.util.TimeZone.getDefault().id
        if (cal.timeZone.id != tz) cal.timeZone = android.icu.util.TimeZone.getTimeZone(tz)
        return cal
    }

    /** "MMMM" בלוח העברי (שם החודש), באזור הזמן הנוכחי. */
    fun hebrewMonthNameFormat(): android.icu.text.SimpleDateFormat {
        val fmt = monthName.get()!!
        val tz = java.util.TimeZone.getDefault().id
        if (fmt.timeZone.id != tz) fmt.timeZone = android.icu.util.TimeZone.getTimeZone(tz)
        return fmt
    }
}
