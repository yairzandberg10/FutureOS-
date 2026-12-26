package com.future.messages.chat

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Messenger
import android.util.Log
import com.google.android.gms.cloudmessaging.CloudMessage
import com.google.android.gms.cloudmessaging.CloudMessagingReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * כתובת ההשכמה של הטלפון הזה (ר' ChatWake): הרשמה ל-Web Push בשירותי Google Play, עם מפתח
 * VAPID שנוצר כאן. בלי שירותי Google Play אין כתובת, ואז ההודעות מגיעות במשיכה הקבועה
 * (ChatSyncWorker) או כשפותחים את האפליקציה.
 */
internal object GooglePush {
    private const val TAG = "GooglePush"
    private const val CHECK_MS = 24 * 60 * 60 * 1000L
    private const val TRIES = 3
    private val lock = Mutex()

    private fun prefs(context: Context) = context.getSharedPreferences("google_push", Context.MODE_PRIVATE)

    fun saved(context: Context): ChatWake.Address? = prefs(context).run {
        ChatWake.Address(getString("token", null) ?: return null, getString("private", null) ?: return null, getString("public", null) ?: return null)
    }

    /**
     * הכתובת הנוכחית, או null כשאי אפשר להעיר את הטלפון הזה. כל כתובת חדשה נבדקת מיד: הטלפון
     * מעיר את עצמו, כי לפעמים Google מוסרת כתובת ואז עונה שהיא לא קיימת (410). פעם ביום בודקים שוב.
     */
    suspend fun address(context: Context): ChatWake.Address? = lock.withLock {
        val p = prefs(context)
        val known = saved(context)
        if (known != null) {
            if (System.currentTimeMillis() - p.getLong("at", 0) < CHECK_MS) return known
            when (check(known)) {
                ChatWake.Result.SENT -> p.edit().putLong("at", System.currentTimeMillis()).apply()
                ChatWake.Result.GONE -> p.edit().remove("token").commit()
                else -> Unit // אין רשת כרגע
            }
            saved(context)?.let { return it }
        }
        val (private, public) = ChatWake.newKeys()
        repeat(TRIES) { n ->
            try {
                val subtype = "wp:" + UUID.randomUUID()
                val address = ChatWake.Address(withTimeout(20_000) { register(context, public, subtype) }, private, public)
                // לפני הבדיקה: ההשכמה שלה כבר צריכה להיות מוכרת ל-PushReceiver
                p.edit().putString("subtype", subtype).commit()
                val result = check(address)
                Log.i(TAG, "Wake address, try ${n + 1}: $result")
                if (result == ChatWake.Result.SENT) {
                    p.edit().putString("token", address.token).putString("private", private).putString("public", public)
                        .putLong("at", System.currentTimeMillis()).commit()
                    return address
                }
            } catch (e: Exception) {
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                Log.w(TAG, "No wake address", e)
            }
            delay(2_000)
        }
        null
    }

    private fun check(address: ChatWake.Address) =
        runCatching { ChatWake.send(address) }.onFailure { Log.w(TAG, "Cannot check the wake address", it) }.getOrDefault(ChatWake.Result.FAILED)

    /**
     * רישום ל-Web Push מול שירותי Google Play, כמו שדפדפן עושה: המפתח הציבורי הוא "השולח",
     * והשם הוא "wp:" ומזהה אקראי. התשובה חוזרת ל-Messenger. (הספרייה של Google, Rpc, מקבלת
     * כתובת שנדחית ב-410.)
     */
    private suspend fun register(context: Context, publicKey: String, subtype: String): String {
        val answer = CompletableDeferred<Bundle>()
        val messenger = Messenger(Handler(Looper.getMainLooper()) { m -> (m.obj as? Intent)?.extras?.let(answer::complete); true })
        // לפי זה שירותי Google יודעים מי ביקש. ה-PendingIntent עצמו לא מפעיל כלום
        val app = PendingIntent.getBroadcast(context, 0, Intent().setPackage("com.google.example.invalidpackage"), PendingIntent.FLAG_IMMUTABLE)
        val request = Intent("com.google.android.c2dm.intent.REGISTER").setPackage("com.google.android.gms")
            .putExtra("app", app).putExtra("google.messenger", messenger).putExtra("scope", "GCM")
        for (name in listOf("sender", "subscription", "X-subscription")) request.putExtra(name, publicKey)
        for (name in listOf("subtype", "X-subtype")) request.putExtra(name, subtype)
        context.startService(request) ?: error("No Google Play services")
        val reply = answer.await()
        val id = reply.getString("registration_id") ?: error("No registration id: ${reply.getString("error")}")
        // לפעמים חוזר עם קידומת "|ID|מספר|:"
        return if (id.startsWith("|")) id.substringAfterLast("|").removePrefix(":") else id
    }

    fun mine(context: Context, subtype: String?) = subtype != null && subtype == prefs(context).getString("subtype", null)

    fun forget(context: Context) {
        prefs(context).edit().clear().commit()
    }
}

/** "יש משהו בתור": מושכים, מפענחים ומציגים התראה. בהשכמה עצמה אין תוכן. */
class PushReceiver : CloudMessagingReceiver() {
    override fun onMessageReceive(context: Context, message: CloudMessage): Int {
        if (!GooglePush.mine(context, message.intent.getStringExtra("subtype"))) return Activity.RESULT_CANCELED
        Log.i("GooglePush", "Woken up")
        // גיבוי: אם הרשת נופלת באמצע, WorkManager ימשיך לבד
        ChatSyncWorker.enqueue(context)
        runBlocking { withTimeoutOrNull(9_000) { FutureChat.sync(context) } }
        return Activity.RESULT_OK
    }
}
