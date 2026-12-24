package com.future.messages.data

import android.content.Context
import android.net.Uri
import com.future.sharednav.systemui.SystemUiTarget
import com.future.sharednav.systemui.TrustedProviders

/**
 * האם הטלפון נעול במסך הנעילה של FutureUI. הוא חלון מעל האפליקציה, ולכן היא עצמה נשארת
 * RESUMED ולא יודעת על זה. אותה שאילתה כמו DeviceLock של החייגן. לא על ה-main thread.
 */
object DeviceLock {
    private val URI: Uri = Uri.parse("content://${SystemUiTarget.SETTINGS_AUTHORITY}/settings")

    fun isSecured(context: Context): Boolean = runCatching {
        if (!TrustedProviders.isTrusted(context, SystemUiTarget.SETTINGS_AUTHORITY)) return@runCatching false
        context.contentResolver.query(URI, arrayOf("device_secured"), null, null, null)?.use { c ->
            val col = c.getColumnIndex("device_secured")
            col >= 0 && c.moveToFirst() && c.getInt(col) == 1
        } ?: false
    }.getOrDefault(false)
}
