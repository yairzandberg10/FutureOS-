package com.future.messages.chat

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log

/**
 * מחזיק את ההאזנה לתור הצ'אט פתוחה גם כש-Messages סגורה (אין Push ב-FutureOS: אין בו
 * שירותי Google Play).
 *
 * בלי התראה קבועה: שירות קדמי חייב להציג התראה, ולכן זה שירות רגיל שמערכת ההפעלה שלנו
 * מחזיקה. FutureUI (או FutureSystemUI ב-ROM), שרצה תמיד כי היא שורת המצב, מתחברת אליו
 * (ChatKeeper שם), וכל עוד היא מחוברת המערכת לא סוגרת אותו. הטלפון פטור מחיסכון בסוללה
 * עבור Messages (FutureUI בטלפון, futureos-power.xml ב-ROM), אחרת במצב שינה עמוק הרשת
 * נחסמת לאפליקציה.
 *
 * כשהצ'אט לא פעיל onBind מחזיר null, FutureUI משחררת, ולא נשאר תהליך ברקע.
 * רשת ביטחון: ChatSyncWorker מושך את התור כל חצי שעה גם אם החיבור נפל בשקט.
 */
class ChatService : Service() {

    override fun onBind(intent: Intent?): IBinder? = if (listen()) Binder() else null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (listen()) return START_STICKY
        stopSelf()
        return START_NOT_STICKY
    }

    private fun listen(): Boolean {
        FutureChat.init(this)
        if (!FutureChat.isActive) return false
        FutureChat.keepListening = true
        FutureChat.attach(this)
        return true
    }

    override fun onDestroy() {
        FutureChat.keepListening = false
        FutureChat.detach()
        super.onDestroy()
    }

    /** מפעיל את השירות אחרי אתחול - בלי זה הודעות צ'אט לא יגיעו עד שפותחים את Messages. */
    class BootReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) start(context)
        }
    }

    companion object {
        /** FutureUI/FutureSystemUI מקשיבות לזה (ChatKeeper) ומתחברות או משחררות. */
        const val ACTION_CHAT_STATE = "com.future.messages.action.CHAT_STATE"
        private val KEEPERS = listOf("com.future.futureui", "com.future.systemui")

        /** לא מפעיל כלום כשהצ'אט לא מוגדר או שלא מחוברים. */
        fun start(context: Context) {
            // הערוץ של ההתראה הקבועה מהגרסאות הקודמות
            context.getSystemService(NotificationManager::class.java)?.deleteNotificationChannel("chat_service")
            if (!ChatBackend.configured) return
            FutureChat.init(context)
            if (!FutureChat.isActive) return
            ChatSyncWorker.keepSyncing(context)
            // עד ש-FutureUI מתחברת. נדחה כשהאפליקציה ברקע ולא פטורה - ואז רק החיבור מחזיק.
            try {
                context.startService(Intent(context, ChatService::class.java))
            } catch (e: IllegalStateException) {
                Log.i("ChatService", "Not started from the background")
            }
            tellKeepers(context)
        }

        fun stop(context: Context) {
            ChatSyncWorker.stopSyncing(context)
            context.stopService(Intent(context, ChatService::class.java))
            tellKeepers(context)
        }

        private fun tellKeepers(context: Context) = KEEPERS.forEach {
            context.sendBroadcast(Intent(ACTION_CHAT_STATE).setPackage(it))
        }
    }
}
