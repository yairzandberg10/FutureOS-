package com.future.messages.receiver

import com.future.sharednav.i18n.tr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import com.future.messages.MainActivity
import com.future.messages.data.SmsRepository

/**
 * מקבל SMS_DELIVER_ACTION - זה מגיע רק כשהאפליקציה היא ברירת המחדל למסרונים.
 * כשאתה ברירת המחדל, המערכת לא כותבת הודעות נכנסות ל-provider בעצמה - זו
 * האחריות של האפליקציה, לכן חייבים לרשום אותן כאן.
 */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val address = messages[0].originatingAddress ?: return
        val body = messages.joinToString("") { it.messageBody ?: "" }
        // DATE הוא זמן הקבלה במכשיר, והזמן מהמרכזייה נשמר ב-DATE_SENT (כמו ב-AOSP).
        // השעון של המרכזייה אצל חלק מהמפעילים זז בשעתיים (שעון מקומי שנשלח כ-UTC),
        // ואז הודעה נכנסת קפצה מעל התשובה שנשלחה אחריה.
        val sentAt = messages[0].timestampMillis
        // מאיזה SIM הגיעה ההודעה - בלי זה במכשיר עם שני SIM תשובה יכלה לצאת מהכרטיס השני
        val subId = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1))

        // הודעת בקרה של צ'אט FutureOS (אימות מספר / לחיצת יד) - לא נשמרת ולא מתריעה
        if (com.future.messages.chat.FutureChat.isControlSms(body)) {
            val pending = goAsync()
            Thread {
                try {
                    kotlinx.coroutines.runBlocking {
                        kotlinx.coroutines.withTimeoutOrNull(9_000) {
                            com.future.messages.chat.FutureChat.onControlSms(context, address, body)
                        }
                    }
                } finally {
                    pending.finish()
                }
            }.start()
            return
        }

        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.DATE_SENT, sentAt)
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
            if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
        }
        // כתיבה לספק ושאילתת איש קשר לא על ה-main thread של ה-receiver (M12)
        val pending = goAsync()
        Thread {
            try {
                // #53: הודעה ממספר חסום נזרקת בשקט (כמו שהמערכת חוסמת שיחות) - בלי שמירה ובלי התראה.
                // לא נבדק במכשיר (אסור לשלוח SMS בבדיקה).
                val blocked = runCatching { android.provider.BlockedNumberContract.isBlocked(context, address) }.getOrDefault(false)
                if (blocked) return@Thread
                // כישלון בשמירה לא מפיל את האפליקציה, והמשתמש עדיין רואה את ההודעה בהתראה.
                runCatching { context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values) }
                    .onFailure { android.util.Log.e("SmsDeliverReceiver", "Cannot store incoming SMS", it) }
                notifyIncoming(context, address, body)
                // מונה ההודעות שלא נקראו בווידג'ט מתעדכן מיד
                com.future.sharednav.widget.FutureContentWidget.refresh(context, com.future.messages.MessagesWidgetProvider::class.java)
            } catch (e: Exception) {
                android.util.Log.e("SmsDeliverReceiver", "Cannot notify about incoming SMS", e)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        /** התראה על הודעה נכנסת - משותפת ל-SMS ול-RCS (RcsStack). */
        fun notifyIncoming(context: Context, address: String, body: String) {
            val channelId = "sms_incoming"
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(channelId, tr("הודעות נכנסות"), NotificationManager.IMPORTANCE_HIGH)
                manager.createNotificationChannel(channel)
            }

            val contact = SmsRepository(context).resolveContact(address)
            // נפתח ישר בשיחה עם השולח (MainActivity קורא smsto:), לא ברשימה הכללית
            val openIntent = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(address)))
                .setClass(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pendingIntent = PendingIntent.getActivity(
                context, address.hashCode(), openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // תשובה מהירה וסימון כנקרא מתוך ההתראה, בלי לפתוח את האפליקציה.
            val notificationId = address.hashCode()
            val threadId = runCatching { Telephony.Threads.getOrCreateThreadId(context, address) }.getOrDefault(-1L)
            // השיחה פתוחה מול העיניים (ולא מתחת למסך הנעילה): ההודעה כבר מופיעה בה
            if (threadId >= 0 && com.future.messages.chat.FutureChat.openThreadId == threadId &&
                !com.future.messages.data.DeviceLock.isSecured(context)
            ) return
            fun action(action: String, requestOffset: Int) = PendingIntent.getBroadcast(
                context, notificationId * 4 + requestOffset,
                Intent(context, NotificationActionReceiver::class.java).setAction(action)
                    .putExtra(NotificationActionReceiver.EXTRA_ADDRESS, address)
                    .putExtra(NotificationActionReceiver.EXTRA_THREAD_ID, threadId)
                    .putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId),
                // התשובה חייבת MUTABLE - המערכת כותבת לתוכה את הטקסט שהוקלד
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (action == NotificationActionReceiver.ACTION_REPLY) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE,
            )
            val replyAction = NotificationCompat.Action.Builder(
                0, tr("תשובה"), action(NotificationActionReceiver.ACTION_REPLY, 1)
            ).addRemoteInput(
                androidx.core.app.RemoteInput.Builder(NotificationActionReceiver.KEY_REPLY).setLabel(tr("תשובה")).build()
            ).setAllowGeneratedReplies(false).build()
            val readAction = NotificationCompat.Action.Builder(
                0, tr("סמן כנקרא"), action(NotificationActionReceiver.ACTION_MARK_READ, 2)
            ).build()

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.sym_action_chat)
                .setContentTitle(com.future.messages.data.NumberActions.displayName(contact.name))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .addAction(replyAction)
                .addAction(readAction)
                .addExtras(android.os.Bundle().apply { putLong(NotificationActionReceiver.EXTRA_THREAD_ID, threadId) })
                .build()

            manager.notify(notificationId, notification)
        }

        /** השיחה נפתחה באפליקציה: ההתראות עליה כבר לא חדשות. */
        fun cancelForThread(context: Context, threadId: Long) {
            if (threadId < 0) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching {
                manager.activeNotifications
                    .filter { it.notification.extras.getLong(NotificationActionReceiver.EXTRA_THREAD_ID, -1L) == threadId }
                    .forEach { manager.cancel(it.tag, it.id) }
            }
        }
    }
}
