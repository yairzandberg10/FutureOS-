package com.future.messages.chat

import android.content.Context
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import com.future.messages.data.DeviceLock
import com.future.messages.receiver.SmsDeliverReceiver
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await

/**
 * הצד של FutureOS בצ'אט (הקוד המשותף ב-chatcore): Messages היא אפליקציית ה-SMS של
 * הטלפון, ולכן ההודעות נשמרות ב-content://sms והיא קוראת בעצמה כל SMS.
 */
internal object ChatPlatform {
    const val NOT_REGISTERED_TTL_MS = 6 * 60 * 60 * 1000L
    const val HANDSHAKE_INTERVAL_MS = 24 * 60 * 60 * 1000L
    const val SETUP_TIMEOUT_MS = 90_000L

    @Suppress("UNUSED_PARAMETER")
    fun messagesUri(context: Context): Uri = Telephony.Sms.CONTENT_URI

    fun threadIdFor(context: Context, address: String): Long = Telephony.Threads.getOrCreateThreadId(context, address)

    fun isLocked(context: Context): Boolean = DeviceLock.isSecured(context)

    fun notifyIncoming(context: Context, phone: String, body: String) = SmsDeliverReceiver.notifyIncoming(context, phone, body)

    /** SMS בקרה: לא נרשם בשיחות (האפליקציה היא אפליקציית ה-SMS, והמערכת לא רושמת בעצמה). */
    fun sendControlSms(context: Context, phone: String, text: String) {
        context.getSystemService(SmsManager::class.java).sendTextMessage(phone, null, text, null, null)
    }

    /** קוד זיהוי ל-SMS Retriever: לא נחוץ, האפליקציה קוראת כל SMS. */
    @Suppress("UNUSED_PARAMETER")
    fun smsTag(context: Context): String? = null

    /** ב-FutureOS אין שירותי Google Play, ולכן אין כתובת השכמה: ChatService מחזיק חיבור פתוח. */
    @Suppress("UNUSED_PARAMETER")
    fun wakeAddress(context: Context): ChatWake.Address? = null

    suspend fun fcmToken(): String? = runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()

    fun onChatActive(context: Context) = ChatService.start(context)

    fun onChatSignedOut(context: Context) = ChatService.stop(context)
}
