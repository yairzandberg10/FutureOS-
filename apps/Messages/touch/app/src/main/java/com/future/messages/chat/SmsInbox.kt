package com.future.messages.chat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Base64
import android.util.Log
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest

/**
 * ה-SMS של הצ'אט (אימות המספר ולחיצת היד) בלי הרשאה לקרוא הודעות: SMS Retriever של Google
 * מוסר לאפליקציה רק SMS שיש בסופו את הקוד שלה ([appCode]). ההאזנה נגמרת אחרי 5 דקות או אחרי
 * הודעה אחת, ולכן היא נפתחת מחדש כל עוד האפליקציה פתוחה או הייתה פתוחה בחצי השעה האחרונה.
 */
class SmsInbox : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
        if (System.currentTimeMillis() - lastSeen(context) < KEEP_LISTENING_MS) listen(context)
        @Suppress("DEPRECATION")
        val status = intent.extras?.get(SmsRetriever.EXTRA_STATUS) as? Status
        if (status?.statusCode != CommonStatusCodes.SUCCESS) return
        val body = intent.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE)?.trim() ?: return
        if (!FutureChat.isControlSms(body)) return
        Log.i(TAG, "Control SMS ${body.split(' ')[1]}")
        val pending = goAsync()
        Thread {
            try {
                runBlocking { withTimeoutOrNull(9_000) { FutureChat.onControlSms(context, null, body) } }
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        private const val TAG = "SmsInbox"
        private const val KEEP_LISTENING_MS = 30 * 60 * 1000L

        private fun prefs(context: Context) = context.getSharedPreferences("sms_inbox", Context.MODE_PRIVATE)
        private fun lastSeen(context: Context) = prefs(context).getLong("seen", 0)

        /** נקרא כשהאפליקציה עולה למסך ויורדת ממנו. */
        fun seen(context: Context) {
            prefs(context).edit().putLong("seen", System.currentTimeMillis()).apply()
            listen(context)
        }

        private fun listen(context: Context) {
            runCatching {
                SmsRetriever.getClient(context.applicationContext).startSmsRetriever()
                    .addOnFailureListener { Log.w(TAG, "SMS Retriever is not available", it) }
            }
        }

        /** 11 תווים: תחילת SHA-256 של שם החבילה ותעודת החתימה (הנוסחה של SMS Retriever). */
        fun appCode(context: Context): String? = runCatching {
            val signer = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo!!.apkContentsSigners[0].toCharsString()
            val hash = MessageDigest.getInstance("SHA-256").digest("${context.packageName} $signer".toByteArray())
            Base64.encodeToString(hash, Base64.NO_WRAP).take(11)
        }.getOrNull()
    }
}
