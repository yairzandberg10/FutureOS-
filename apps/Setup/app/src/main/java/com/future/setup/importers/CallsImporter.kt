package com.future.setup.importers

import android.content.ContentValues
import android.content.Context
import android.provider.CallLog
import com.future.transfer.protocol.Tally
import org.json.JSONArray

class CallsImporter(private val context: Context) {
    private val known = HashSet<String>()

    init {
        context.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE), null, null, null)?.use { c ->
            while (c.moveToNext()) known += key(c.getString(0).orEmpty(), c.getLong(1))
        }
    }

    /** To the second: Bluetooth gives the time without milliseconds, and the same call may come both ways. */
    private fun key(number: String, date: Long) = numberKey(number) + "|" + date / 1000

    fun add(items: JSONArray): Tally {
        var existing = 0
        val rows = ArrayList<ContentValues>()
        for (i in 0 until items.length()) {
            val o = items.getJSONObject(i)
            val number = o.optString("n")
            val date = o.optLong("d")
            if (date <= 0) continue
            if (!known.add(key(number, date))) { existing++; continue }
            rows += ContentValues().apply {
                put(CallLog.Calls.NUMBER, number)
                put(CallLog.Calls.DATE, date)
                put(CallLog.Calls.DURATION, o.optLong("s"))
                put(CallLog.Calls.CACHED_NAME, o.optString("name").takeIf { it.isNotBlank() })
                put(CallLog.Calls.NEW, 0)
                put(CallLog.Calls.IS_READ, 1)
                put(
                    CallLog.Calls.TYPE,
                    when (o.optString("t")) {
                        "out" -> CallLog.Calls.OUTGOING_TYPE; "miss" -> CallLog.Calls.MISSED_TYPE
                        "reject" -> CallLog.Calls.REJECTED_TYPE; "block" -> CallLog.Calls.BLOCKED_TYPE; else -> CallLog.Calls.INCOMING_TYPE
                    },
                )
            }
        }
        val added = if (rows.isEmpty()) 0 else context.contentResolver.bulkInsert(CallLog.Calls.CONTENT_URI, rows.toTypedArray())
        return Tally(added = added, existing = existing, failed = rows.size - added)
    }
}
