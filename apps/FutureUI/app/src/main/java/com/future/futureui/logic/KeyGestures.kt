package com.future.futureui.logic

/**
 * לחיצה קצרה מול החזקה ארוכה של מקש (* למרכז הבקרה, # למרכז ההתראות).
 * הטיימר עצמו (Handler) נשאר בשירות; כאן רק ההחלטה, כדי שתיבדק ב-JVM.
 *
 * DOWN ראשון מתחיל את ההחזקה, וחזרות (repeatCount > 0) שייכות לאותה מחווה.
 * UP לפני שהטיימר רץ = לחיצה קצרה. אחרי שהטיימר רץ ה-UP לא עושה כלום.
 */
class LongPressGesture {
    var pending: Boolean = false
        private set

    /** true = DOWN ראשון: השירות מבטל טיימר קודם ומתחיל חדש. */
    fun onDown(repeatCount: Int): Boolean {
        if (repeatCount != 0) return false
        pending = true
        return true
    }

    /** true = לחיצה קצרה: השירות מבטל את הטיימר ומשדר את הלחיצה הקצרה. */
    fun onUp(): Boolean {
        if (!pending) return false
        pending = false
        return true
    }

    /** הטיימר רץ: זו החזקה ארוכה, וה-UP שאחריה לא ייחשב ללחיצה קצרה. */
    fun onLongPress() {
        pending = false
    }
}

/**
 * לחיצה כפולה על OK (פותחת את העוזר הקולי): DOWN שני תוך [windowMs] מהראשון.
 * ה-UP של הלחיצה השנייה נבלע, כדי שלא יגיע לאפליקציה שבחזית.
 */
class DoubleClickDetector(private val windowMs: Long) {
    private var lastDown = 0L
    private var swallowNextUp = false

    /** true = זו הלחיצה השנייה. */
    fun onDown(now: Long): Boolean {
        if (lastDown != 0L && now - lastDown < windowMs) {
            lastDown = 0L
            swallowNextUp = true
            return true
        }
        lastDown = now
        return false
    }

    /** true = ה-UP הזה שייך ללחיצה הכפולה ויש לבלוע אותו. */
    fun onUp(): Boolean {
        if (!swallowNextUp) return false
        swallowNextUp = false
        return true
    }
}
