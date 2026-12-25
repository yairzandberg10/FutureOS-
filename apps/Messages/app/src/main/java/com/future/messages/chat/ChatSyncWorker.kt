package com.future.messages.chat

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * משיכת תור הצ'אט אחרי Push. קודם הסנכרון רץ חסום בתוך onMessageReceived עם
 * timeout של 18 שניות - קרוב מאוד למגבלת 20 השניות של FCM, ובלי ניסיון חוזר
 * כשהרשת נפלה באמצע. כעבודה מזורזת ב-WorkManager יש לה זמן משלה ו-retry.
 */
class ChatSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        FutureChat.sync(applicationContext)
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ChatSyncWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            // כמה Push ברצף = סנכרון אחד (APPEND_OR_REPLACE כדי לא לאבד push שהגיע באמצע משיכה)
            WorkManager.getInstance(context).enqueueUniqueWork("chat-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        /**
         * משיכה קבועה, למקרה שהחיבור הפתוח נפל בלי שהטלפון ידע (קורה ברשת סלולרית כשהמעבד ישן).
         * חצי שעה ולא 15 דקות: כל משיכה נספרת במכסת הקריאות החינמית של Firestore.
         */
        fun keepSyncing(context: Context) {
            val request = PeriodicWorkRequestBuilder<ChatSyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun stopSyncing(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }

        private const val PERIODIC = "chat-sync-periodic"
    }
}
