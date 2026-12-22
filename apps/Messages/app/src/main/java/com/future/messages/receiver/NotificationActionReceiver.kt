package com.future.messages.receiver

import android.app.NotificationManager
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.future.messages.data.SmsRepository
import com.future.sharednav.i18n.tr

/**
 * פעולות מתוך התראת הודעה נכנסת: תשובה מהירה (RemoteInput) וסימון כנקרא -
 * בלי לפתוח את האפליקציה. רץ ב-goAsync כי שתיהן כותבות לספק ה-SMS.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val address = intent.getStringExtra(EXTRA_ADDRESS) ?: return
        val threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1L)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY)?.toString()?.trim()
        val pending = goAsync()
        Thread {
            try {
                val repository = SmsRepository(context)
                if (intent.action == ACTION_REPLY && !reply.isNullOrEmpty() && repository.sendMessage(address, reply) == null) {
                    // בלי זה ההתראה נסגרת כאילו התשובה יצאה, והטקסט שהוקלד אובד
                    SmsDeliverReceiver.notifyIncoming(context, address, tr("לא נשלח") + ": " + reply)
                    return@Thread
                }
                if (threadId >= 0) repository.markThreadRead(threadId)
                context.getSystemService(NotificationManager::class.java).cancel(notificationId)
            } catch (e: Exception) {
                Log.w("NotificationAction", "action ${intent.action} failed", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_REPLY = "com.future.messages.ACTION_REPLY"
        const val ACTION_MARK_READ = "com.future.messages.ACTION_MARK_READ"
        const val KEY_REPLY = "reply_text"
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_THREAD_ID = "thread_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
