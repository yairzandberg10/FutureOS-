package com.future.futureui.utils

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/**
 * מטמון משותף לשם ולאייקון של אפליקציה, לפי package - למרכז ההתראות ולבאנר
 * הקופץ. קודם כל פריט ברשימה קרא ל-getApplicationInfo ול-getApplicationLabel
 * בתוך ה-composition (על ה-main thread) ופענח את האייקון מחדש בכל פתיחה.
 *
 * [label] ו-[icon] חוסמות (IPC ל-PackageManager בפעם הראשונה) - לקרוא מ-thread
 * רקע; [cachedLabel] ו-[cachedIcon] רק קוראות מהמטמון ומתאימות ל-main.
 * מטמון בזיכרון בלבד: עדכון של אפליקציה שמחליף לה אייקון יופיע אחרי שהתהליך
 * של FutureUI יופעל מחדש, או כשהרשומה תצא מה-LRU.
 */
object AppIconCache {

    // 48 אייקונים של 64-68px ב-ARGB: בערך 0.9MB לכל היותר
    private val icons = LruCache<String, ImageBitmap>(48)
    private val labels = LruCache<String, String>(128)

    private fun iconKey(pkg: String, px: Int) = "$pkg@$px"

    fun cachedLabel(pkg: String): String? = labels.get(pkg)

    fun cachedIcon(pkg: String, px: Int): ImageBitmap? = icons.get(iconKey(pkg, px))

    /** שם האפליקציה; אם היא לא מותקנת - החלק האחרון של שם החבילה (כמו קודם). */
    fun label(context: Context, pkg: String): String {
        labels.get(pkg)?.let { return it }
        val label = try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg.substringAfterLast(".")
        }
        labels.put(pkg, label)
        return label
    }

    /** אייקון האפליקציה בגודל [px]x[px], או null אם אין. */
    fun icon(context: Context, pkg: String, px: Int): ImageBitmap? {
        val key = iconKey(pkg, px)
        icons.get(key)?.let { return it }
        val bitmap: ImageBitmap? = try {
            context.packageManager.getApplicationIcon(pkg).toBitmap(width = px, height = px).asImageBitmap()
        } catch (e: Exception) {
            android.util.Log.w("AppIconCache", "icon for $pkg failed", e)
            null
        }
        if (bitmap != null) icons.put(key, bitmap)
        return bitmap
    }
}
