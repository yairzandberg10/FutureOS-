package com.future.futureui.notificationcenter.logic

import com.future.futureui.utils.safeText
import android.app.Notification
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.mutableStateListOf
import com.future.futureui.controlcenter.logic.ControlManager
import com.future.futureui.controlcenter.service.MediaControlService

class NotificationCenterManager(private val context: Context) {
    val notifications = mutableStateListOf<StatusBarNotification>()
    val controlManager = ControlManager(context)

    /** מעביר הלאה לניקוי ה-listeners של ControlManager - יש לקרוא מ-onDestroy()/onInterrupt() של השירות שמחזיק את המופע הזה. */
    fun dispose() {
        controlManager.dispose()
    }

    fun updateNotifications() {
        val list = readNotifications() ?: return
        applyNotifications(list)
    }

    /**
     * כמו [updateNotifications], אבל הקריאה (IPC ל-NotificationManager וסינון) רצה
     * ב-thread רקע, ורק ההחלפה של הרשימה חוזרת ל-main - בפעם אחת, כך שהרשימה לא
     * מתרנדרת פעמיים (ריקה ואז מלאה).
     */
    suspend fun refreshNotifications() {
        val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            readNotifications()?.also { prewarm(it) }
        } ?: return
        applyNotifications(list)
    }

    /** שם ואייקון לכל אפליקציה ברשימה נטענים כאן, ברקע, כדי שהשורות לא יחכו להם על ה-main. */
    private fun prewarm(list: List<StatusBarNotification>) {
        list.asSequence().map { it.packageName }.distinct().forEach { pkg ->
            com.future.futureui.utils.AppIconCache.label(context, pkg)
            com.future.futureui.utils.AppIconCache.icon(context, pkg, com.future.futureui.notificationcenter.ui.NOTIFICATION_ICON_PX)
        }
    }

    /** null = ה-listener לא מופעל (לא נוגעים ברשימה הקיימת, כמו קודם). */
    private fun readNotifications(): List<StatusBarNotification>? {
        if (!MediaControlService.isEnabled(context)) return null
        val active = runCatching { MediaControlService.instance?.activeNotifications }.getOrNull()
        return active?.filter { isShowingNotification(it) }.orEmpty()
    }

    private fun applyNotifications(list: List<StatusBarNotification>) {
        notifications.clear()
        notifications.addAll(list)
    }

    private fun isShowingNotification(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        // Filter out ongoing or system notifications that might be noisy if desired
        // For now, show everything that has a title or text
        val title = n.safeText(Notification.EXTRA_TITLE)
        val text = n.safeText(Notification.EXTRA_TEXT)
        return !title.isNullOrBlank() || !text.isNullOrBlank()
    }

    /** אם ה-Listener לא מחובר (הרשאה לא ניתנה, או שהשירות עוד לא נקשר מחדש אחרי
     * הפעלה מחדש של המכשיר), מבקש את ההרשאה במקום לא לעשות כלום בשקט - זו
     * הייתה הסיבה ש"נקה הכל" ו"מחק" נראו כאילו לא עובדים בכלל. */
    private fun requestListenerAccessIfNeeded(): Boolean {
        if (MediaControlService.isEnabled(context) && MediaControlService.instance != null) return true
        try {
            val intent = Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.w("NotificationCenterManag", "requestListenerAccessIfNeeded failed", e)
        }
        return false
    }

    fun clearAll() {
        if (!requestListenerAccessIfNeeded()) return
        MediaControlService.instance?.cancelAllNotifications()
        notifications.clear()
    }

    fun dismissNotification(sbn: StatusBarNotification) {
        if (!requestListenerAccessIfNeeded()) return
        MediaControlService.instance?.cancelNotification(sbn.key)
        notifications.remove(sbn)
    }

    fun toggleDnd() {
        controlManager.handleControlToggle("dnd")
    }

    fun launchApp(packageName: String) {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        } catch (e: Exception) {
            android.util.Log.e("NotificationCenter", "Failed to launch app: $packageName", e)
        }
    }

    fun openNotificationSettings(packageName: String) {
        try {
            val intent = Intent().apply {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    action = android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
                    putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                } else {
                    action = "android.settings.APP_NOTIFICATION_SETTINGS"
                    putExtra("app_package", packageName)
                    putExtra("app_uid", context.packageManager.getApplicationInfo(packageName, 0).uid)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e("NotificationCenter", "Failed to open settings: $packageName", e)
        }
    }
}
