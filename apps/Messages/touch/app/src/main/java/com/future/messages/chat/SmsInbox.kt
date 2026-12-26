package com.future.messages.chat

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * ה-SMS של הצ'אט (אימות המספר ולחיצת היד) בלי הרשאה לקרוא הודעות: SMS Retriever של Google
 * מוסר לאפליקציה רק SMS שיש בסופו את הקוד שלה ([appCode]). ההאזנה נגמרת אחרי 5 דקות או אחרי
 * הודעה אחת, ולכן היא נפתחת מחדש כל עוד האפליקציה פתוחה או הייתה פתוחה בחצי השעה האחרונה.
 */
class SmsInbox : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
        startedAt = 0L
        if (System.currentTimeMillis() - lastSeen(context) < KEEP_LISTENING_MS) {
            listen(context)
            // שירותי Google סוגרים את ההאזנה שהסתיימה רק אחרי השידור הזה, ולפעמים יחד איתה את החדשה.
            // אי אפשר לשאול אותם אם ההאזנה פתוחה, אז פותחים שוב כמה פעמים
            val later = Handler(Looper.getMainLooper())
            for (wait in longArrayOf(2_000, 6_000, 14_000, 30_000)) later.postDelayed({ startedAt = 0L; listen(context) }, wait)
        }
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

        /** לפני שליחת SMS שמחכים לתשובה עליו: ההאזנה כבר פתוחה כשהתשובה מגיעה. חוסם, מ-thread רקע. */
        fun listenNow(context: Context) {
            if (SystemClock.elapsedRealtime() - startedAt < 60_000 && startedAt > 0) return
            startedAt = SystemClock.elapsedRealtime()
            runCatching { Tasks.await(SmsRetriever.getClient(context.applicationContext).startSmsRetriever(), 5, TimeUnit.SECONDS) }
                .onFailure { startedAt = 0L; Log.w(TAG, "SMS Retriever is not available", it) }
        }

        /** מתי נפתחה ההאזנה הנוכחית. פתיחה נוספת באמצע מחליפה אותה, ו-SMS שמגיע ברגע הזה הולך לאיבוד. */
        @Volatile private var startedAt = 0L

        private fun listen(context: Context) {
            if (SystemClock.elapsedRealtime() - startedAt < 4 * 60_000 && startedAt > 0) return
            startedAt = SystemClock.elapsedRealtime()
            runCatching {
                SmsRetriever.getClient(context.applicationContext).startSmsRetriever()
                    .addOnFailureListener { startedAt = 0L; Log.w(TAG, "SMS Retriever is not available", it) }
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
