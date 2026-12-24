package com.future.futurelauncher.logic

/** טלפון שנמכר (ro.futureos.locked=1). אותה בדיקה כמו ClosedPhoneLock ב-FutureUI. */
object SoldPhone {
    fun isLockedValue(value: String?): Boolean = value?.trim() == "1"

    fun isLocked(): Boolean = isLockedValue(
        runCatching {
            Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java)
                .invoke(null, "ro.futureos.locked") as? String
        }.getOrNull()
    )
}
