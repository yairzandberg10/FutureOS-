package com.future.futurelauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings

/**
 * ההפעלה הראשונה: עד שהסטאפ (apps/Setup) מסתיים, מסך הבית פותח אותו במקום להיפתח בעצמו.
 * אין בטלפון מסך בית שני - כך שאם הסטאפ חסר או תקול, מסך הבית פשוט נפתח כרגיל.
 */
object FirstSetup {
    private const val PACKAGE = "com.future.setup"
    /** נכתב על ידי הסטאפ בסיום (Setup SetupState.DONE). */
    private const val DONE = "futureos_setup_done"
    /** הסטאפ מחזיר לכאן עם הסימון הזה, גם כשהמערכת סירבה לשמור את DONE - אחרת הוא היה נפתח שוב ושוב. */
    private const val EXTRA_FINISHED = "com.future.setup.FINISHED"

    fun openIfNeeded(activity: Activity): Boolean {
        val prefs = activity.getSharedPreferences("first_setup", Context.MODE_PRIVATE)
        if (activity.intent?.getBooleanExtra(EXTRA_FINISHED, false) == true) prefs.edit().putBoolean("done", true).apply()
        if (prefs.getBoolean("done", false)) return false
        if (Settings.Global.getInt(activity.contentResolver, DONE, 0) == 1) {
            prefs.edit().putBoolean("done", true).apply()
            return false
        }
        // רק הסטאפ של ה-ROM, ולא אפליקציה שהותקנה בשם הזה.
        val system = runCatching { activity.packageManager.getApplicationInfo(PACKAGE, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
        if (!system) return false
        return runCatching {
            activity.startActivity(Intent("com.future.setup.action.FIRST_SETUP").setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
}
