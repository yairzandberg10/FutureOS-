package com.future.setup.importers

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import android.util.Base64
import com.future.sharednav.root.RootShell
import com.future.transfer.protocol.Tally
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable

/**
 * Text and picture messages. Only the messages app may write them, so the WRITE_SMS door is opened for
 * this app when a transfer brings messages and closed again in [close], also after a failure.
 */
class MessagesImporter(private val context: Context) : Closeable {
    private val known = HashSet<String>()
    private val knownMms = HashSet<String>()

    init {
        RootShell.run("appops set ${context.packageName} WRITE_SMS allow")
        context.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.DATE, Telephony.Sms.BODY), null, null, null)?.use { c ->
            while (c.moveToNext()) known += key(c.getString(0).orEmpty(), c.getLong(1), c.getString(2).orEmpty())
        }
        runCatching {
            context.contentResolver.query(Telephony.Mms.CONTENT_URI, arrayOf(Telephony.Mms.DATE, Telephony.Mms.THREAD_ID), null, null, null)?.use { c ->
                while (c.moveToNext()) knownMms += "${c.getLong(0)}|${c.getLong(1)}"
            }
        }
    }

    private fun key(address: String, date: Long, body: String) = numberKey(address) + "|" + date / 1000 + "|" + body.hashCode()

    fun add(items: JSONArray): Tally {
        var tally = Tally()
        for (i in 0 until items.length()) {
            val m = items.getJSONObject(i)
            val address = m.optString("a")
            val date = m.optLong("d")
            if (address.isBlank() || date <= 0) { tally += Tally(refused = 1); continue }
            tally += runCatching { if (m.optBoolean("mms")) mms(m, address, date) else sms(m, address, date) }.getOrDefault(Tally(failed = 1))
        }
        return tally
    }

    private fun sms(m: JSONObject, address: String, date: Long): Tally {
        if (!known.add(key(address, date, m.optString("b")))) return Tally(existing = 1)
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, address)
            put(Telephony.Sms.BODY, m.optString("b"))
            put(Telephony.Sms.DATE, date)
            put(Telephony.Sms.TYPE, if (m.optString("t") == "in") Telephony.Sms.MESSAGE_TYPE_INBOX else Telephony.Sms.MESSAGE_TYPE_SENT)
            put(Telephony.Sms.READ, if (m.optBoolean("r", true)) 1 else 0)
            put(Telephony.Sms.SEEN, 1)
        }
        val uri = context.contentResolver.insert(Telephony.Sms.CONTENT_URI, values)
        // Without the right to write, Android answers with a made-up address that ends in 0.
        return if (uri != null && uri.lastPathSegment != "0") Tally(added = 1) else Tally(failed = 1)
    }

    private fun mms(m: JSONObject, address: String, date: Long): Tally {
        val cr = context.contentResolver
        val people = address.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val thread = Telephony.Threads.getOrCreateThreadId(context, people)
        if (!knownMms.add("${date / 1000}|$thread")) return Tally(existing = 1)
        val incoming = m.optString("t") == "in"
        val uri = cr.insert(
            Telephony.Mms.CONTENT_URI,
            ContentValues().apply {
                put(Telephony.Mms.THREAD_ID, thread)
                put(Telephony.Mms.DATE, date / 1000)
                put(Telephony.Mms.MESSAGE_BOX, if (incoming) Telephony.Mms.MESSAGE_BOX_INBOX else Telephony.Mms.MESSAGE_BOX_SENT)
                put(Telephony.Mms.READ, if (m.optBoolean("r", true)) 1 else 0)
                put(Telephony.Mms.SEEN, 1)
                put(Telephony.Mms.MESSAGE_TYPE, if (incoming) 132 else 128) // a received / a sent message
                put(Telephony.Mms.MMS_VERSION, 18)
                put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.multipart.related")
            },
        ) ?: return Tally(failed = 1)
        val id = ContentUris.parseId(uri)
        if (id <= 0) return Tally(failed = 1)
        people.forEach { p ->
            cr.insert(Uri.parse("content://mms/$id/addr"), ContentValues().apply { put("address", p); put("type", if (incoming) 137 else 151); put("charset", 106) })
        }
        val parts = Uri.parse("content://mms/$id/part")
        m.optString("b").takeIf { it.isNotEmpty() }?.let { text ->
            cr.insert(parts, ContentValues().apply { put("mid", id); put("ct", "text/plain"); put("chset", 106); put("text", text); put("cid", "<text>"); put("cl", "text.txt") })
        }
        val pictures = m.optJSONArray("parts") ?: JSONArray()
        for (i in 0 until pictures.length()) {
            val p = pictures.getJSONObject(i)
            val type = p.optString("ct").takeIf { it.startsWith("image/") } ?: continue
            val part = cr.insert(parts, ContentValues().apply { put("mid", id); put("ct", type); put("cid", "<image$i>"); put("cl", "image$i") }) ?: continue
            cr.openOutputStream(part)?.use { it.write(Base64.decode(p.optString("b"), Base64.DEFAULT)) }
        }
        return Tally(added = 1)
    }

    override fun close() { RootShell.run("appops set ${context.packageName} WRITE_SMS default") }
}
