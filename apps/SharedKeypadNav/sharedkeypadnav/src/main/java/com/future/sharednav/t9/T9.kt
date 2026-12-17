package com.future.sharednav.t9

/**
 * חיפוש T9 טהור (בלי android.*) לעברית ולאותיות לטיניות, משותף לאפליקציות.
 * המיפוי עצמו הוא T9DigitMap (HEBREW / ENGLISH) - כאן רק ההתאמה.
 *
 * [matches] ו-[matchesAnyWord] זהים בדיוק להתנהגות של T9Search ב-Music וב-Contact
 * (שעברו לכאן): שם עם אות עברית כלשהי מותאם במיפוי העברי בלבד, אחרת במיפוי
 * הלטיני (באותיות קטנות); ספרה בלי אותיות (0, 1) מתאימה רק לעצמה.
 * נבדק ב-T9Test.
 */
object T9 {

    /** מקש → אותיות עבריות (כולל סופיות). */
    val HEBREW: Map<Char, String> get() = T9DigitMap.HEBREW

    /** מקש → אותיות לטיניות קטנות. */
    val LATIN: Map<Char, String> get() = T9DigitMap.ENGLISH

    /** אות (עברית או לטינית, גדולה או קטנה) → הספרה שלה במקלדת; null לתו שאינו אות במיפוי. */
    private val DIGIT_OF: Map<Char, Char> = buildMap {
        for ((digit, letters) in T9DigitMap.ENGLISH) for (c in letters) { put(c, digit); put(c.uppercaseChar(), digit) }
        for ((digit, letters) in T9DigitMap.HEBREW) for (c in letters) put(c, digit)
    }

    /** הספרה של [char] (עברית או לטינית), או null. */
    fun digitOf(char: Char): Char? = DIGIT_OF[char]

    /** הטקסט כרצף ספרות T9: אות → ספרה, ספרה נשארת, כל תו אחר נשמט. */
    fun toDigits(text: String): String = buildString {
        for (c in text) {
            val d = DIGIT_OF[c]
            when {
                d != null -> append(d)
                c in '0'..'9' -> append(c)
            }
        }
    }

    /** true אם [digits] מתאים לתחילת [text] (אחרי trim). ריק מתאים תמיד. */
    fun matches(text: String, digits: String): Boolean {
        if (digits.isEmpty()) return true
        val normalized = text.trim()
        val hebrew = normalized.any { T9DigitMap.isHebrew(it) }
        val map = if (hebrew) T9DigitMap.HEBREW else T9DigitMap.ENGLISH
        val name = if (hebrew) normalized else normalized.lowercase()
        if (digits.length > name.length) return false
        for (i in digits.indices) {
            val digit = digits[i]
            val possibleChars = map[digit] ?: digit.toString()
            if (name[i] !in possibleChars) return false
        }
        return true
    }

    /** true אם [digits] מתאים לתחילת מילה כלשהי ב-[text] (מופרדות ברווח, מקף או גרש/גרשיים). */
    fun matchesAnyWord(text: String, digits: String): Boolean {
        if (digits.isEmpty()) return true
        return text.split(' ', '-', '"', '\'').any { word -> word.isNotEmpty() && matches(word, digits) }
    }
}
