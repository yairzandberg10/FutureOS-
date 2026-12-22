package com.future.sharednav.root

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager

/**
 * הפקודה לסגירת אפליקציה מהאפליקציות האחרונות. force-stop מבטל גם את כל ההתראות
 * המתוזמנות (AlarmManager) של האפליקציה, ולכן סגירת השעון ביטלה בשקט את כל השעונים
 * המעוררים, וסגירת המשימות את כל התזכורות.
 *
 * אפליקציה שמבקשת RECEIVE_BOOT_COMPLETED היא אפליקציה שיש לה מה לתזמן מחדש אחרי הפעלה.
 * אותה סוגרים ב-am kill: התהליך ברקע נסגר והתזמונים נשארים.
 */
object AppCloser {
    fun command(context: Context, packageName: String): String? {
        if (!RootShell.isSafeToken(packageName)) return null
        return command(packageName, hasScheduledWork(context, packageName))
    }

    fun hasScheduledWork(context: Context, packageName: String): Boolean =
        context.packageManager.checkPermission(Manifest.permission.RECEIVE_BOOT_COMPLETED, packageName) ==
            PackageManager.PERMISSION_GRANTED

    internal fun command(packageName: String, hasScheduledWork: Boolean): String =
        "am ${if (hasScheduledWork) "kill" else "force-stop"} ${RootShell.quote(packageName)}"
}
