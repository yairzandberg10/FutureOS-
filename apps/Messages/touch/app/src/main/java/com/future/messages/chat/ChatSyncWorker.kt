package com.future.messages.chat

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** משיכת התור: אחרי השכמה, וכל 15 דקות (המינימום של אנדרואיד) למקרה שהשכמה לא הגיעה. */
class ChatSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        FutureChat.sync(applicationContext)
        FutureChat.shareWakeAddress(applicationContext)
        Result.success()
    } catch (e: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ChatSyncWorker>().setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniqueWork("chat-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        fun keepSyncing(context: Context) {
            val request = PeriodicWorkRequestBuilder<ChatSyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("chat-sync-periodic", ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun stopSyncing(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork("chat-sync-periodic")
        }
    }
}
