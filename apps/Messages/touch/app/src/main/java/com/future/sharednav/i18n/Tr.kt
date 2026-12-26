package com.future.sharednav.i18n

/**
 * הקוד המשותף (chatcore) קורא ל-tr() של FutureOS. הגרסה הזו בעברית בלבד, ולכן אין כאן תרגום,
 * רק ניסוח ששונה מזה של הטלפון.
 */
private val WORDING = mapOf(
    "ה-SMS לא חזר. בדוק שהמספר נכון ושיש קליטה, ונסה שוב." to
        "ה-SMS לא חזר לטלפון. בדקו שהמספר הוא של הטלפון הזה ושיש קליטה, ונסו שוב.",
)

fun tr(he: String): String = WORDING[he] ?: he
