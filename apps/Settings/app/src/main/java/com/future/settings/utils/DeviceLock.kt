package com.future.settings.utils

/**
 * הטלפון שנמכר (בניית user) מסומן ro.futureos.locked=1 ב-vendor/futureos/config/futureos.mk.
 * בטלפון כזה אין מצב מפתחים ואין מסך "אפשרויות למפתחים": משם אפשר להדליק ADB
 * ולהתקין APK, וזה סותר את הטלפון הסגור. בטלפון פיתוח המאפיין ריק ושום דבר לא משתנה.
 */
object DeviceLock {
    const val PROP_LOCKED = "ro.futureos.locked"

    val locked: Boolean by lazy { isLockedValue(readSystemProperty(PROP_LOCKED)) }

    fun isLockedValue(value: String?): Boolean = value?.trim() == "1"

    private fun readSystemProperty(key: String): String? = try {
        Class.forName("android.os.SystemProperties")
            .getMethod("get", String::class.java)
            .invoke(null, key) as? String
    } catch (e: Exception) {
        null
    }
}
