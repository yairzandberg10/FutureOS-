package com.future.contact.util

import com.future.sharednav.t9.T9

/** חיפוש חיזוי T9 על שמות אנשי קשר - מיפוי עברי בנוסף לאנגלי, כי שם איש קשר
 * יכול להיות בכל אחת מהשפות. ההתאמה עצמה עברה ל-SharedKeypadNav (T9) - זהה
 * להתנהגות שהייתה כאן (ר' T9Test ו-T9SearchTest). */
object T9Search {
    fun matches(name: String, query: String): Boolean = T9.matches(name, query)

    /** true אם query (רצף ספרות T9) תואם קידומת של מילה כלשהי בתוך name (לא
     * רק תחילת המחרוזת כולה) - כי אנשי קשר נשמרים בדרך כלל כ"שם פרטי שם
     * משפחה" והמשתמש עשוי לחפש לפי כל אחד מהם. */
    fun matchesAnyWord(name: String, query: String): Boolean = T9.matchesAnyWord(name, query)
}
