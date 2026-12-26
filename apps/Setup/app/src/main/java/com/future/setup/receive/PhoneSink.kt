package com.future.setup.receive

import android.content.Context
import com.future.setup.SetupState
import com.future.setup.importers.CalendarImporter
import com.future.setup.importers.CallsImporter
import com.future.setup.importers.ContactsImporter
import com.future.setup.importers.FilesImporter
import com.future.setup.importers.MessagesImporter
import com.future.setup.importers.SettingsImporter
import com.future.transfer.protocol.DataSink
import com.future.transfer.protocol.FileMeta
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.Part
import com.future.transfer.protocol.Tally
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable

/** Everything that reaches the phone, by any route, goes through here and only ever adds. */
class PhoneSink(private val context: Context, private val listener: Listener) : DataSink, Closeable {
    interface Listener {
        fun onHello(name: String)
        fun onPlan(parts: List<Part>)
        fun onProgress(kind: String, tally: Tally, bytes: Long)
    }

    // Each reads what is already on the phone, so it's built when its kind first arrives.
    private val contacts by lazy { ContactsImporter(context) }
    private val calls by lazy { CallsImporter(context) }
    private val messages = lazy { MessagesImporter(context) }
    private val calendar by lazy { CalendarImporter(context) }
    val files by lazy { FilesImporter(context) }

    override val accepts: List<String> = Kinds.ORDER

    override fun welcome(): JSONObject = JSONObject().put("name", SetupState.name(context).let { if (it.isBlank()) "Future Phone" else "Future Phone - $it" })

    override fun onHello(from: JSONObject) = listener.onHello(from.optString("name").take(60))
    override fun onPlan(parts: List<Part>) = listener.onPlan(parts)
    override fun onProgress(kind: String, tally: Tally, bytes: Long) = listener.onProgress(kind, tally, bytes)

    override fun addItems(kind: String, items: JSONArray): Tally = try {
        write(kind, items)
    } catch (e: SecurityException) {
        // The owner of a phone in use said no to this kind. The rest goes on.
        Tally(refused = items.length())
    }

    private fun write(kind: String, items: JSONArray): Tally = when (kind) {
        Kinds.CONTACTS -> contacts.add(items)
        Kinds.CALLS -> calls.add(items)
        Kinds.SMS -> messages.value.add(items)
        Kinds.CALENDAR -> calendar.add(items)
        Kinds.SETTINGS -> SettingsImporter(context).add(items)
        else -> Tally(refused = items.length())
    }

    override fun has(kind: String, file: FileMeta) = files.has(kind, file)
    override fun freeBytes() = files.freeBytes()
    override fun create(kind: String, file: FileMeta) = files.create(kind, file)

    override fun close() { if (messages.isInitialized()) messages.value.close() }
}
