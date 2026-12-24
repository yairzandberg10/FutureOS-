package com.future.dialer.telecom

import android.telecom.Call

/** האם מקש הניתוק צריך לסיים את השיחה: כל שיחה קיימת, חוץ ממצלצלת (שם הוא דוחה). */
fun canHangUp(state: Int?): Boolean = when (state) {
    null, Call.STATE_RINGING, Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> false
    else -> true
}
