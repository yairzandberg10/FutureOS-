package com.future.systemui.security

import android.content.Context
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import com.future.systemui.CommandQueue
import com.future.systemui.Feature

/**
 * הטלפון שנמכר (ro.futureos.locked=1, נקבע בבניית user ב-vendor/futureos/config/futureos.mk)
 * סגור ברמת המערכת. בבניית AOSP, FutureSystemUI היא ה-SystemUI ו-HandoverFeature מכבה את
 * שירותי הנגישות של FutureUI, כך שה-ClosedPhoneLock של FutureUI לא רץ שם אף פעם. לכן אותה
 * מדיניות מוחלת גם כאן, בכל הפעלה של SystemUIService (עלייה והפעלה מחדש של ה-SystemUI).
 *
 * עותק של apps/FutureUI/.../security/ClosedPhoneLock.kt (FutureSystemUI לא תלויה ב-FutureUI).
 * שינוי ברשימה צריך להיעשות בשני הקבצים; security/security-check.py בודק את שניהם.
 * בטלפון פיתוח (המאפיין ריק) שום דבר לא משתנה.
 */
object ClosedPhoneLock {
    const val PROP_LOCKED = "ro.futureos.locked"

    @Suppress("DEPRECATION")
    val RESTRICTIONS = listOf(
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_DEBUGGING_FEATURES,
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_ADD_USER,
        // פרופיל עבודה הוא "משתמש" נוסף עם מנהל מכשיר משלו, שיכול להתקין בו אפליקציות
        UserManager.DISALLOW_ADD_MANAGED_PROFILE,
        // אין תעודות CA/פרטי גישה ידניים ואין VPN: שתי הדרכים לפענח או להפנות את התעבורה
        UserManager.DISALLOW_CONFIG_CREDENTIALS,
        UserManager.DISALLOW_CONFIG_VPN,
        // אין דיסק USB (OTG) ואין העברת קבצים ל/מהמחשב: שתי הדרכים להכניס APK בלי רשת
        UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA,
        UserManager.DISALLOW_USB_FILE_TRANSFER,
    )

    fun isLockedValue(value: String?): Boolean = value?.trim() == "1"

    fun isLocked(): Boolean = isLockedValue(readSystemProperty(PROP_LOCKED))

    /** מחזיר כמה הגבלות הוחלו (0 בטלפון פיתוח). */
    @Suppress("DEPRECATION")
    fun apply(context: Context): Int {
        if (!isLocked()) return 0
        var applied = 0
        val um = context.getSystemService(UserManager::class.java)
        for (r in RESTRICTIONS) {
            if (runCatching { um?.setUserRestriction(r, true) }.isSuccess) applied++
        }
        val cr = context.contentResolver
        runCatching { Settings.Global.putInt(cr, Settings.Global.ADB_ENABLED, 0) }
        runCatching { Settings.Global.putInt(cr, "adb_wifi_enabled", 0) }
        runCatching { Settings.Global.putInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) }
        Log.i("FutureSystemUI", "closed phone: $applied/${RESTRICTIONS.size} restrictions")
        return applied
    }

    private fun readSystemProperty(key: String): String? = try {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, key) as? String
    } catch (e: Exception) {
        null
    }
}

/** ראשונה ברשימת ה-features: ההגבלות מוחלות לפני שכל חלק אחר של ה-SystemUI עולה. */
class ClosedPhoneLockFeature : Feature {
    override fun start(context: Context, commandQueue: CommandQueue) {
        runCatching { ClosedPhoneLock.apply(context) }
            .onFailure { Log.e("FutureSystemUI", "closed phone lock failed", it) }
    }
}
