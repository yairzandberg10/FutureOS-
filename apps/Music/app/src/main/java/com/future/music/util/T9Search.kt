package com.future.music.util

import com.future.sharednav.t9.T9

/** חיפוש חיזוי T9 על שמות שירים/אמנים/אלבומים - מיפוי עברי (פריסת מקלדת T9
 * עברית סטנדרטית) בנוסף למיפוי האנגלי, כי תוכן המוזיקה יכול להיות בשתי השפות.
 * ההתאמה עצמה עברה ל-SharedKeypadNav (T9) - זהה להתנהגות שהייתה כאן
 * (ר' T9Test ו-T9SearchTest). */
object T9Search {
    fun matches(name: String, query: String): Boolean = T9.matches(name, query)

    /** true אם query (רצף ספרות T9) תואם קידומת של מילה כלשהי בתוך name (לא רק תחילת המחרוזת כולה). */
    fun matchesAnyWord(name: String, query: String): Boolean = T9.matchesAnyWord(name, query)
}
