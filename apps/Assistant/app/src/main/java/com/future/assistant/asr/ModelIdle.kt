package com.future.assistant.asr

/**
 * ההחלטה מתי לשחרר את מודל התמלול מהזיכרון (ר' LocalSpeechEngine.releaseIfIdle),
 * בלי אנדרואיד - כדי שאפשר לבדוק אותה ב-JUnit.
 */
internal object ModelIdle {
    enum class Decision {
        /** לשחרר עכשיו. */
        RELEASE,
        /** עוד לא עבר מספיק זמן - לבדוק שוב בהמשך. */
        WAIT,
        /** מוחזק (חלון העוזר, הקלטה) או לא טעון - לא עושים כלום. */
        KEEP,
    }

    fun decide(loaded: Boolean, holds: Int, idleForMs: Long, limitMs: Long): Decision = when {
        !loaded -> Decision.KEEP
        holds > 0 -> Decision.KEEP
        idleForMs >= limitMs -> Decision.RELEASE
        else -> Decision.WAIT
    }
}
