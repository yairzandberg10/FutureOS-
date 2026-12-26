package com.future.futureui.statusbar.service

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.future.sharednav.actions.FutureUIActions

/**
 * שומר את צ'אט FutureOS של Messages ער בלי התראה קבועה.
 *
 * אין ב-FutureOS שירותי Google Play, ולכן אין Push: Messages חייבת להחזיק חיבור פתוח.
 * שירות קדמי עושה את זה, אבל אנדרואיד מחייב אותו להציג התראה כל הזמן. FutureUI רצה תמיד
 * (היא שורת המצב), וכל עוד היא מחוברת לשירות של Messages המערכת לא סוגרת אותו.
 *
 * כשהצ'אט לא פעיל Messages מחזירה null (onNullBinding), והחיבור משוחרר עד שהיא מודיעה
 * שהמצב השתנה. אחרי עדכון של Messages החיבור מת (onBindingDied) ונפתח מחדש.
 */
class ChatKeeper(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            Log.i(TAG, "chat connection is held")
        }

        // התהליך של Messages נפל: המערכת מקימה אותו שוב לבד, החיבור נשאר
        override fun onServiceDisconnected(name: ComponentName) = Unit
        override fun onNullBinding(name: ComponentName) = release()
        override fun onBindingDied(name: ComponentName) {
            release()
            handler.postDelayed(hold, REBIND_MS)
        }
    }
    private val hold = Runnable { hold() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            // תמיד מחדש: אם התנתקו מהצ'אט, onBind מחזיר עכשיו null והתהליך משוחרר
            release()
            handler.removeCallbacks(hold)
            handler.post(hold)
        }
    }

    fun start() {
        // רק Messages (חתומה כמונו) יכולה לשלוח את זה
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(ACTION_CHAT_STATE), FutureUIActions.PERMISSION_SYSTEM, null, ContextCompat.RECEIVER_EXPORTED,
        )
        hold()
    }

    fun stop() {
        handler.removeCallbacks(hold)
        runCatching { context.unregisterReceiver(receiver) }
        release()
    }

    private fun hold() {
        if (bound) return
        val intent = Intent().setClassName(MESSAGES, "$MESSAGES.chat.ChatService")
        // גם חיבור שנכשל נרשם אצל המערכת, ולכן תמיד משוחרר ב-unbindService
        bound = true
        val ok = runCatching { context.bindService(intent, connection, Context.BIND_AUTO_CREATE) }
            .onFailure { Log.w(TAG, "cannot hold the chat connection", it) }.getOrDefault(false)
        if (!ok) release()
    }

    private fun release() {
        if (!bound) return
        bound = false
        runCatching { context.unbindService(connection) }
    }

    private companion object {
        const val TAG = "ChatKeeper"
        const val MESSAGES = "com.future.messages"
        const val ACTION_CHAT_STATE = "com.future.messages.action.CHAT_STATE"
        const val REBIND_MS = 3_000L
    }
}
