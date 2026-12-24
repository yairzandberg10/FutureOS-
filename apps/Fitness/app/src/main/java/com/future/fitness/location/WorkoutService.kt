package com.future.fitness.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.future.fitness.R

/**
 * שירות קדמי לאימון עם GPS. אנדרואיד מפסיק לתת מיקום לאפליקציה כשהמסך כבה, ולכן בלעדיו
 * ריצה עם הטלפון בכיס לא נמדדה: הזמן התקדם והמרחק נעצר. המדידה עצמה נשארת ב-[RunTracker];
 * השירות רק שומר שהמיקום והמעבד ימשיכו לעבוד, ונסגר עם מסך האימון.
 */
class WorkoutService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(NOTIFICATION_ID, buildNotification(intent?.getStringExtra(EXTRA_TITLE)), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: Exception) {
            Log.w(TAG, "foreground start failed", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Fitness:workout")
                .apply { acquire(MAX_WORKOUT_MS) }
        }
        return START_NOT_STICKY
    }

    /** האפליקציה נסגרה מרשימת האחרונות - האימון נגמר איתה. */
    override fun onTaskRemoved(rootIntent: Intent?) = stopSelf()

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    private fun buildNotification(title: String?): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "אימון פעיל", NotificationManager.IMPORTANCE_LOW)
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title ?: "אימון פעיל")
            .setContentText("המרחק נמדד גם כשהמסך כבוי")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "WorkoutService"
        private const val CHANNEL_ID = "workout"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_TITLE = "title"
        private const val MAX_WORKOUT_MS = 6 * 60 * 60 * 1000L

        /** רק כשהמסך מוצג. startService ולא startForegroundService: עצירה מיד אחרי ההפעלה לא מפילה את האפליקציה. */
        fun start(context: Context, title: String) {
            runCatching { context.startService(Intent(context, WorkoutService::class.java).putExtra(EXTRA_TITLE, title)) }
                .onFailure { Log.w(TAG, "start failed", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WorkoutService::class.java))
        }
    }
}
