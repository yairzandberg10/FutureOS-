package com.future.messages.chat

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Push מ-FCM: ה-Cloud Function שולחת רק "יש משהו בתור", בלי תוכן. המשיכה
 * והפענוח רצים ב-ChatSyncWorker, לא בתוך onMessageReceived (מגבלת 20 שניות).
 */
class ChatPushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        ChatSyncWorker.enqueue(applicationContext)
    }

    override fun onNewToken(token: String) {
        FutureChat.init(applicationContext)
        FutureChat.onNewPushToken(token)
    }
}
