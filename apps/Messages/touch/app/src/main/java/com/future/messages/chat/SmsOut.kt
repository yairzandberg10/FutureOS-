package com.future.messages.chat

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import com.future.messages.data.Inbox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * שליחת SMS. כשאין הרשאה (באנדרואיד 15 ומעלה היא חסומה לאפליקציה שהותקנה מקובץ, עד שמאשרים
 * "הגדרות מוגבלות") ה-SMS נפתח מוכן באפליקציית ההודעות של הטלפון, ושם לוחצים שליחה.
 */
object SmsOut {
    class ByHand(val phone: String, val text: String)

    private val _byHand = MutableStateFlow<ByHand?>(null)
    val byHand: StateFlow<ByHand?> = _byHand

    fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun control(context: Context, phone: String, text: String) {
        if (allowed(context)) send(context, phone, text, NOT_A_MESSAGE) else _byHand.value = ByHand(phone, text)
    }

    /** הודעה רגילה, לשורה שכבר נשמרה. */
    fun message(context: Context, id: Long, phone: String, text: String) {
        if (allowed(context)) {
            send(context, phone, text, id)
        } else {
            Inbox.setSent(context, id, ok = false)
            _byHand.value = ByHand(phone, text)
        }
    }

    fun openByHand(context: Context) {
        val sms = _byHand.value ?: return
        _byHand.value = null
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", sms.phone, null)).putExtra("sms_body", sms.text)
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w("SmsOut", "No SMS app", it) }
    }

    fun dropByHand() { _byHand.value = null }

    private fun send(context: Context, phone: String, text: String, id: Long) {
        try {
            val manager = context.getSystemService(SmsManager::class.java).let {
                // שני כרטיסים בלי ברירת מחדל ל-SMS: הכרטיס של ברירת המחדל הכללית
                val sub = SubscriptionManager.getDefaultSubscriptionId()
                if (SmsManager.getDefaultSmsSubscriptionId() == SubscriptionManager.INVALID_SUBSCRIPTION_ID &&
                    sub != SubscriptionManager.INVALID_SUBSCRIPTION_ID
                ) it.createForSubscriptionId(sub) else it
            }
            val parts = manager.divideMessage(text)
            val sent = ArrayList(parts.indices.map { result(context, SmsResult.SENT, id, it, parts.size) })
            val delivered = ArrayList(parts.indices.map { result(context, SmsResult.DELIVERED, id, it, parts.size) })
            manager.sendMultipartTextMessage(phone, null, parts, sent, delivered)
        } catch (e: Exception) {
            Log.w("SmsOut", "Cannot send SMS", e)
            failed(context, id)
        }
    }

    internal fun failed(context: Context, id: Long) {
        if (id == NOT_A_MESSAGE) FutureChat.onControlSmsFailed("ה-SMS לא יצא מהטלפון. בדקו שיש כרטיס SIM, קליטה ויתרה, ונסו שוב.")
        else Inbox.setSent(context, id, ok = false)
    }

    private var requests = 0
    private fun result(context: Context, action: String, id: Long, part: Int, parts: Int): PendingIntent = PendingIntent.getBroadcast(
        context, synchronized(this) { ++requests },
        Intent(context, SmsResult::class.java).setAction(action).putExtra("id", id).putExtra("last", part == parts - 1),
        PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal const val NOT_A_MESSAGE = -1L
}

/** תוצאת השליחה והמסירה, מהמערכת. */
class SmsResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", SmsOut.NOT_A_MESSAGE)
        val last = intent.getBooleanExtra("last", true)
        when (intent.action) {
            SENT -> if (resultCode != Activity.RESULT_OK) SmsOut.failed(context, id)
            else if (last && id != SmsOut.NOT_A_MESSAGE) Inbox.setSent(context, id, ok = true)
            DELIVERED -> if (last && id != SmsOut.NOT_A_MESSAGE && resultCode == Activity.RESULT_OK) Inbox.setDelivered(context, id)
        }
    }

    companion object {
        const val SENT = "com.future.messages.touch.SENT"
        const val DELIVERED = "com.future.messages.touch.DELIVERED"
    }
}
