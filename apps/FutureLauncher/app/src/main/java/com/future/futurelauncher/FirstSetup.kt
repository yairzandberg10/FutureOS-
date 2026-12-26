package com.future.futurelauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import com.future.sharednav.security.SameSigner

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
        val system = runCatching { activity.packageManager.getApplicationInfo(PACKAGE, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
        val waiting = Settings.Global.getString(activity.contentResolver, DONE) == "0"
        if (!trusted(system, waiting) { SameSigner.matches(activity, PACKAGE) }) return false
        return runCatching {
            activity.startActivity(Intent("com.future.setup.action.FIRST_SETUP").setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }

    /**
     * רק הסטאפ של הטלפון, ולא אפליקציה שהותקנה בשם הזה: אפליקציית מערכת (ROM), או סטאפ בחתימה שלנו בטלפון
     * שערכת הצריבה סימנה כחדש ([DONE] = "0", ר' aosp/rom-repack/kit-gsi/install_apps.ps1). שם האפליקציות
     * מותקנות ב-/data אחרי האתחול הראשון. בלי הסימון, התקנה של הסטאפ בטלפון שכבר בשימוש לא פותחת אותו.
     */
    /**
     * הסמל של הסטאפ (Setup, activity-alias Look) מיועד רק לטלפון שכבר היה בשימוש כשהסטאפ הותקן בו, כדי לעבור על
     * המסכים בלי לשנות כלום. בטלפון שנמכר (סטאפ במערכת, או ערכת הצריבה שכתבה את [DONE]) הוא לא מוצג בשום מקום.
     */
    fun iconHidden(context: Context, packageName: String): Boolean = packageName == PACKAGE && !inUse(
        system = runCatching { context.packageManager.getApplicationInfo(PACKAGE, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(true),
        done = Settings.Global.getString(context.contentResolver, DONE),
    )

    internal fun inUse(system: Boolean, done: String?): Boolean = !system && done == null

    internal fun trusted(system: Boolean, waiting: Boolean, ourSigner: () -> Boolean): Boolean = system || (waiting && ourSigner())
}
