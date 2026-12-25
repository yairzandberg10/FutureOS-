package com.future.messages.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.future.messages.R
import com.future.messages.chat.FutureChat
import com.future.messages.data.Inbox
import com.future.messages.data.LocalMessages

/** התראה על הודעה חדשה. אין כאן התראה קבועה: האפליקציה לא מחזיקה שירות פתוח. */
object Alerts {
    private const val CHANNEL = "messages"

    fun allowed(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    fun message(context: Context, phone: String, body: String) {
        val threadId = LocalMessages.threadIdFor(context, phone)
        // השיחה פתוחה מול העיניים
        if (FutureChat.openThreadId == threadId) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "הודעות חדשות", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, threadId.toInt(),
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN).putExtra(MainActivity.EXTRA_ADDRESS, phone),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFFF3434.toInt())
            .setContentTitle(ltr(Inbox.nameOf(context, phone)))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        manager.notify(threadId.toInt(), notification)
    }

    fun clear(context: Context, threadId: Long) = context.getSystemService(NotificationManager::class.java).cancel(threadId.toInt())
}
