package com.future.messages.chat

import android.content.Context
import android.net.Uri
import com.future.messages.data.LocalMessages
import com.future.messages.ui.Alerts

/** הצד של אנדרואיד רגיל בצ'אט (הקוד המשותף ב-chatcore, והצד של FutureOS ב-Messages/app). */
internal object ChatPlatform {
    // קצר: בניסיון בין שני טלפונים השני נרשם דקה אחרי הראשון
    const val NOT_REGISTERED_TTL_MS = 5_000L
    const val HANDSHAKE_INTERVAL_MS = 10 * 60 * 1000L
    /** SMS שמגיע אחרי הזמן הזה עדיין מאמת: זה רק מתי לומר שהוא לא חזר ולהציע ניסיון נוסף. */
    const val SETUP_TIMEOUT_MS = 40_000L

    fun messagesUri(context: Context): Uri = LocalMessages.uri(context)

    fun threadIdFor(context: Context, address: String): Long = LocalMessages.threadIdFor(context, address)

    @Suppress("UNUSED_PARAMETER")
    fun isLocked(context: Context): Boolean = false

    fun notifyIncoming(context: Context, phone: String, body: String) = Alerts.message(context, phone, body)

    fun sendControlSms(context: Context, phone: String, text: String) {
        SmsInbox.listenNow(context)
        SmsOut.control(context, phone, text)
    }

    fun smsTag(context: Context): String? = SmsInbox.appCode(context)

    suspend fun wakeAddress(context: Context): ChatWake.Address? = GooglePush.address(context)

    /** אין שרת ששולח Push דרך Firebase. ההשכמה עוברת ישר בין הטלפונים (ChatWake). */
    fun fcmToken(): String? = null

    fun onChatActive(context: Context) = ChatSyncWorker.keepSyncing(context)

    fun onChatSignedOut(context: Context) {
        ChatSyncWorker.stopSyncing(context)
        GooglePush.forget(context)
    }
}
