package com.future.messages.chat

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.android.gms.cloudmessaging.CloudMessage
import com.google.android.gms.cloudmessaging.CloudMessagingReceiver
import com.google.android.gms.cloudmessaging.Rpc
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
        try {
            val token = withTimeout(20_000) { register(context, public) }
            p.edit().putString("token", token).putLong("at", System.currentTimeMillis()).commit()
            // בלי הכתובת עצמה: רק שהיא בצורה שאנשי הקשר מקבלים (ChatWake.Address.parse)
            Log.i(TAG, "Wake address registered, ${token.length} characters, usable: ${ChatWake.Address.parse(saved(context)!!.toJson()) != null}")
        } catch (e: Exception) {
            Log.w(TAG, "No wake address", e)
        }
        saved(context)
    }

    private suspend fun register(context: Context, publicKey: String): String {
        val request = Bundle().apply {
            putString("scope", "GCM")
            for (name in listOf("sender", "subscription", "X-subscription")) putString(name, publicKey)
            for (name in listOf("subtype", "X-subtype")) putString(name, SUBTYPE)
        }
        val answer = Rpc(context.applicationContext).send(request).await()
        val id = answer.getString("registration_id") ?: error("No registration id: ${answer.getString("error")}")
        // לפעמים חוזר עם קידומת "|ID|מספר|:"
        return if (id.startsWith("|")) id.substringAfterLast("|").removePrefix(":") else id
    }

    fun forget(context: Context) {
        prefs(context).edit().clear().commit()
    }

    const val SUBTYPE = "wp:inbox"
}

/** "יש משהו בתור": מושכים, מפענחים ומציגים התראה. בהשכמה עצמה אין תוכן. */
class PushReceiver : CloudMessagingReceiver() {
    override fun onMessageReceive(context: Context, message: CloudMessage): Int {
        if (message.intent.getStringExtra("subtype") != GooglePush.SUBTYPE) return Activity.RESULT_CANCELED
        Log.i("GooglePush", "Woken up")
        // גיבוי: אם הרשת נופלת באמצע, WorkManager ימשיך לבד
        ChatSyncWorker.enqueue(context)
        runBlocking { withTimeoutOrNull(9_000) { FutureChat.sync(context) } }
        return Activity.RESULT_OK
    }
}
