package com.future.sharednav.systemui

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * האם ספק התוכן בכתובת הזו שייך לאפליקציה של FutureOS (אותה חתימה כמו שלנו).
 *
 * ה-ContentProvider-ים של FutureUI ושל המקלדת מוגנים בהרשאת חתימה - אבל ההגנה
 * הזו היא על הספק, לא על הלקוח. כשהאפליקציה האמיתית לא מותקנת, אפליקציה זרה יכולה
 * לתפוס את אותה כתובת (authority), ואז כל אפליקציות הסוויטה קוראות ממנה ערכים
 * ושולחות אליה עדכונים. לפני כל גישה בודקים למי הכתובת שייכת בפועל.
 */
object TrustedProviders {
    /** תשובה שמורה: מי הבעלים, האם מהימן, ומתי נבדק (elapsedRealtime). */
    private class Entry(val owner: String, val ok: Boolean, val checkedAt: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    /** כמה זמן תשובה שמורה תקפה בלי לשאול שוב את PackageManager (IPC). */
    private const val TTL_MS = 60_000L

    fun isTrusted(context: Context, authority: String): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        // קודם המטמון: resolveContentProvider הוא IPC, ונקרא בכל גישה לספק (theme וכו').
        cache[authority]?.let { e -> if (now - e.checkedAt in 0L until TTL_MS) return e.ok }
        val pm = context.packageManager
        val owner = runCatching { pm.resolveContentProvider(authority, 0)?.packageName }.getOrNull() ?: return false
        cache[authority]?.let { e ->
            if (e.owner == owner) {
                cache[authority] = Entry(owner, e.ok, now)
                return e.ok
            }
        }
        val ok = owner == context.packageName ||
            // לא checkSignatures: ב-ROM של הטלפון הוא מחזיר התאמה לכל אפליקציה (ראו SameSigner)
            com.future.sharednav.security.SameSigner.matches(context, owner)
        cache[authority] = Entry(owner, ok, now)
        return ok
    }
}
