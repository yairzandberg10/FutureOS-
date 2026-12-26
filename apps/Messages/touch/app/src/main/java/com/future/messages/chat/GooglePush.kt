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
import com.google.android.gms.cloudmessaging.Rpc
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * כתובת ההשכמה של הטלפון הזה (ר' ChatWake): הרשמה ל-Web Push בשירותי Google Play, עם מפתח
 * VAPID שנוצר כאן. בלי שירותי Google Play אין כתובת, ואז ההודעות מגיעות במשיכה הקבועה
 * (ChatSyncWorker) או כשפותחים את האפליקציה.
 */
internal object GooglePush {
    private const val TAG = "GooglePush"
    private const val REFRESH_MS = 24 * 60 * 60 * 1000L
    private val lock = Mutex()

    private fun prefs(context: Context) = context.getSharedPreferences("google_push", Context.MODE_PRIVATE)

    fun saved(context: Context): ChatWake.Address? = prefs(context).run {
        ChatWake.Address(getString("token", null) ?: return null, getString("private", null) ?: return null, getString("public", null) ?: return null)
    }

    /** הכתובת הנוכחית. פעם ביום נרשמים שוב, כי Google יכולה להחליף אותה. */
    suspend fun address(context: Context): ChatWake.Address? = lock.withLock {
        val p = prefs(context)
        val known = saved(context)
        if (known != null && System.currentTimeMillis() - p.getLong("at", 0) < REFRESH_MS) return known
        if (p.getString("private", null) == null) {
            val (private, public) = ChatWake.newKeys()
            p.edit().putString("private", private).putString("public", public).commit()
        }
        val public = p.getString("public", null)!!
        for (way in listOf("rpc", "service")) for (subtype in listOf(SUBTYPE, "wp:" + java.util.UUID.randomUUID(), "wp:https://futureos.invalid/#" + java.util.UUID.randomUUID().toString().dropLast(3) + "-V2")) {
            try {
                val token = withTimeout(20_000) { register(context, public, subtype, way) }
                p.edit().putString("token", token).putString("subtype", subtype).putLong("at", System.currentTimeMillis()).commit()
                val result = ChatWake.send(saved(context)!!)
                Log.i(TAG, "Wake address registered by $way as ${subtype.take(12)}, ${token.length} characters: $result")
                if (result == ChatWake.Result.SENT) return saved(context)
            } catch (e: Exception) {
                Log.w(TAG, "No wake address by $way", e)
            }
        }
        saved(context)
    }

    private suspend fun register(context: Context, publicKey: String, subtype: String, way: String): String {
        val request = Bundle().apply {
            putString("scope", "GCM")
            for (name in listOf("sender", "subscription", "X-subscription")) putString(name, publicKey)
            for (name in listOf("subtype", "X-subtype")) putString(name, subtype)
        }
        val answer = if (way == "rpc") Rpc(context.applicationContext).send(request).await() else byService(context, request)
        val id = answer.getString("registration_id") ?: error("No registration id: ${answer.getString("error")}")
        // לפעמים חוזר עם קידומת "|ID|מספר|:"
        return if (id.startsWith("|")) id.substringAfterLast("|").removePrefix(":") else id
    }

    /** הדרך הישנה: שירות של Google Play, והתשובה חוזרת ל-Messenger. */
    private suspend fun byService(context: Context, request: Bundle): Bundle {
        val answer = CompletableDeferred<Bundle>()
        val messenger = Messenger(Handler(Looper.getMainLooper()) { m -> (m.obj as? Intent)?.extras?.let(answer::complete); true })
        context.startService(
            Intent("com.google.android.c2dm.intent.REGISTER").setPackage("com.google.android.gms").putExtras(request)
                .putExtra("google.messenger", messenger)
                .putExtra("app", PendingIntent.getBroadcast(context, 0, Intent().setPackage("com.google.example.invalidpackage"), PendingIntent.FLAG_IMMUTABLE))
        )
        return answer.await()
    }

    fun mine(context: Context, subtype: String?) = subtype != null && subtype == prefs(context).getString("subtype", SUBTYPE)

    fun forget(context: Context) {
        prefs(context).edit().clear().commit()
    }

    const val SUBTYPE = "wp:inbox"
}

/** "יש משהו בתור": מושכים, מפענחים ומציגים התראה. בהשכמה עצמה אין תוכן. */
class PushReceiver : CloudMessagingReceiver() {
    override fun onMessageReceive(context: Context, message: CloudMessage): Int {
        Log.i("GooglePush", "Message with ${message.intent.extras?.keySet()}")
        if (!GooglePush.mine(context, message.intent.getStringExtra("subtype"))) return Activity.RESULT_CANCELED
        Log.i("GooglePush", "Woken up")
        // גיבוי: אם הרשת נופלת באמצע, WorkManager ימשיך לבד
        ChatSyncWorker.enqueue(context)
        runBlocking { withTimeoutOrNull(9_000) { FutureChat.sync(context) } }
        return Activity.RESULT_OK
    }
}
