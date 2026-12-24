package com.future.transfer.protocol

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * The small part of OBEX that a car uses to read a phone's contacts, call history (PBAP) and
 * messages (MAP) over Bluetooth. Every phone that pairs with a car answers it, so it works
 * without installing anything on the old phone: an iPhone, a Nokia, or a kosher keypad phone.
 */
class ObexClient(input: InputStream, private val output: OutputStream) : Closeable {
    private val input = DataInputStream(input)
    private var connection: Int? = null
    private var maxPacket = 1024

    class Refused(val code: Int) : IOException("OBEX response 0x%02x".format(code))
    class Response(val body: ByteArray, val params: ByteArray)
    private class Packet(val code: Int, val fixed: ByteArray, val headers: List<Pair<Int, ByteArray>>) {
        fun all(id: Int) = headers.filter { it.first == id }.map { it.second }
    }

    fun connect(target: ByteArray, params: ByteArray? = null) {
        val fixed = byteArrayOf(0x10, 0) + short(MAX)
        val r = exchange(CONNECT, fixed, listOfNotNull(TARGET to target, params?.let { APP_PARAMS to it }), 4)
        if (r.code != SUCCESS) throw Refused(r.code)
        maxPacket = maxOf(255, ByteBuffer.wrap(r.fixed, 2, 2).short.toInt() and 0xFFFF)
        connection = r.all(CONNECTION_ID).firstOrNull()?.let { ByteBuffer.wrap(it).int }
    }

    /** Goes into [folder], or back to the top with null. */
    fun setPath(folder: String?) {
        val r = exchange(SET_PATH, byteArrayOf(2, 0), id() + (NAME to text(folder.orEmpty())), 0)
        if (r.code != SUCCESS) throw Refused(r.code)
    }

    fun get(name: String?, type: String, params: ByteArray? = null): Response {
        val headers = id() + listOfNotNull(
            name?.let { NAME to text(it) },
            TYPE to (type.toByteArray(Charsets.US_ASCII) + byteArrayOf(0)),
            params?.let { APP_PARAMS to it },
        )
        val body = ByteArrayOutputStream()
        var appParams = ByteArray(0)
        var r = exchange(GET, ByteArray(0), headers, 0)
        while (true) {
            if (r.code != SUCCESS && r.code != CONTINUE) throw Refused(r.code)
            (r.all(BODY) + r.all(END_OF_BODY)).forEach { body.write(it) }
            r.all(APP_PARAMS).firstOrNull()?.let { appParams = it }
            if (r.code == SUCCESS) return Response(body.toByteArray(), appParams)
            if (body.size() > MAX_BODY) throw IOException("OBEX answer too large")
            r = exchange(GET, ByteArray(0), id(), 0)
        }
    }

    fun disconnect() { runCatching { exchange(DISCONNECT, ByteArray(0), id(), 0) } }

    private fun id() = connection?.let { listOf(CONNECTION_ID to ByteBuffer.allocate(4).putInt(it).array()) }.orEmpty()

    private fun exchange(code: Int, fixed: ByteArray, headers: List<Pair<Int, ByteArray>>, responseFixed: Int): Packet {
        val h = ByteArrayOutputStream()
        for ((hid, value) in headers) {
            h.write(hid)
            // The two top bits say how the value is written: 0xC0 = four bytes without a length.
            if (hid and 0xC0 != 0xC0) h.write(short(value.size + 3))
            h.write(value)
        }
        val length = 3 + fixed.size + h.size()
        output.write(byteArrayOf(code.toByte()) + short(length) + fixed + h.toByteArray())
        output.flush()

        val rc = input.readUnsignedByte()
        val rl = input.readUnsignedShort()
        if (rl < 3 + responseFixed) throw IOException("bad OBEX packet")
        val data = ByteArray(rl - 3).also { input.readFully(it) }
        val list = ArrayList<Pair<Int, ByteArray>>()
        var p = responseFixed
        while (p < data.size) {
            val hid = data[p].toInt() and 0xFF
            val (start, end) = when (hid and 0xC0) {
                0xC0 -> p + 1 to p + 5
                0x80 -> p + 1 to p + 2
                else -> {
                    if (p + 3 > data.size) throw IOException("bad OBEX header")
                    p + 3 to p + (((data[p + 1].toInt() and 0xFF) shl 8) or (data[p + 2].toInt() and 0xFF))
                }
            }
            if (end < start || end > data.size) throw IOException("bad OBEX header")
            list += hid to data.copyOfRange(start, end)
            p = end
        }
        return Packet(rc, data.copyOf(responseFixed), list)
    }

    override fun close() {
        disconnect()
        runCatching { output.close() }
        runCatching { input.close() }
    }

    companion object {
        private const val CONNECT = 0x80
        private const val DISCONNECT = 0x81
        private const val GET = 0x83
        private const val SET_PATH = 0x85
        private const val SUCCESS = 0xA0
        private const val CONTINUE = 0x90
        private const val NAME = 0x01
        private const val TYPE = 0x42
        private const val TARGET = 0x46
        private const val BODY = 0x48
        private const val END_OF_BODY = 0x49
        private const val APP_PARAMS = 0x4C
        private const val CONNECTION_ID = 0xCB
        private const val MAX = 0xFFFE
        private const val MAX_BODY = 64 * 1024 * 1024

        private fun short(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
        /** UTF-16 with a closing zero; an empty name is an empty header. */
        private fun text(s: String) = if (s.isEmpty()) ByteArray(0) else s.toByteArray(Charsets.UTF_16BE) + byteArrayOf(0, 0)
        fun param(tag: Int, vararg value: Int) = byteArrayOf(tag.toByte(), value.size.toByte()) + ByteArray(value.size) { value[it].toByte() }
        fun uuid(hex: String) = hex.replace("-", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}

/** Contacts and call history, the way a car asks for them (Phone Book Access Profile). */
object PhoneBook {
    const val SERVICE_UUID = "0000112f-0000-1000-8000-00805f9b34fb"
    private val TARGET = ObexClient.uuid("796135f0-f0c5-11d8-0966-0800200c9a66")

    class Result(val contacts: List<JSONObject>, val calls: List<JSONObject>)

    fun pull(input: InputStream, output: OutputStream, onStep: (String) -> Unit = {}): Result {
        ObexClient(input, output).use { c ->
            c.connect(TARGET)
            onStep(Kinds.CONTACTS)
            // All of them, vCard 3.0. The SIM's own book is optional, most phones answer "not found".
            val all = ObexClient.param(7, 1) + ObexClient.param(4, 0xFF, 0xFF)
            val contacts = ArrayList<JSONObject>()
            contacts += VCard.contacts(text(c.get("telecom/pb.vcf", "x-bt/phonebook", all)))
            runCatching { contacts += VCard.contacts(text(c.get("SIM1/telecom/pb.vcf", "x-bt/phonebook", all))) }
            onStep(Kinds.CALLS)
            val calls = ArrayList<JSONObject>()
            for ((book, type) in listOf("ich" to "in", "och" to "out", "mch" to "miss")) {
                runCatching { calls += VCard.calls(text(c.get("telecom/$book.vcf", "x-bt/phonebook", all)), type) }
            }
            return Result(contacts, calls)
        }
    }

    private fun text(r: ObexClient.Response) = String(r.body, Charsets.UTF_8)
}

/** Text messages (Message Access Profile). A phone may share only new ones; then this comes back empty. */
object MessageBox {
    const val SERVICE_UUID = "00001132-0000-1000-8000-00805f9b34fb"
    private val TARGET = ObexClient.uuid("bb582b40-420c-11db-b0de-0800200c9a66")
    private const val PAGE = 200

    fun pull(input: InputStream, output: OutputStream, limit: Int = 20_000, onCount: (Int) -> Unit = {}): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        ObexClient(input, output).use { c ->
            c.connect(TARGET)
            for ((folder, type) in listOf("inbox" to "in", "sent" to "out")) {
                runCatching {
                    c.setPath(null); c.setPath("telecom"); c.setPath("msg"); c.setPath(folder)
                }.getOrNull() ?: continue
                var offset = 0
                while (out.size < limit) {
                    val params = ObexClient.param(1, PAGE shr 8, PAGE and 0xFF) + ObexClient.param(2, offset shr 8, offset and 0xFF)
                    val page = runCatching { listing(String(c.get("", "x-bt/MAP-msg-listing", params).body, Charsets.UTF_8)) }.getOrNull() ?: break
                    for (m in page) {
                        val handle = m["handle"] ?: continue
                        if (m["type"]?.startsWith("SMS") == false) continue
                        val body = runCatching {
                            body(String(c.get(handle, "x-bt/message", ObexClient.param(0x0A, 0) + ObexClient.param(0x14, 1)).body, Charsets.UTF_8))
                        }.getOrNull() ?: continue
                        val address = (if (type == "in") m["sender_addressing"] else m["recipient_addressing"]).orEmpty()
                        val time = m["datetime"]?.let { DateTime.parse(it) } ?: continue
                        if (address.isEmpty()) continue
                        out += JSONObject().put("a", address).put("b", body).put("d", time).put("t", type).put("r", m["read"] != "no")
                        onCount(out.size)
                    }
                    if (page.size < PAGE) break
                    offset += page.size
                }
            }
        }
        return out
    }

    private val MSG = Regex("<msg\\s([^>]*?)/?>")
    private val ATTR = Regex("([a-z_]+)\\s*=\\s*\"([^\"]*)\"")

    internal fun listing(xml: String): List<Map<String, String>> = MSG.findAll(xml).map { m ->
        ATTR.findAll(m.groupValues[1]).associate { it.groupValues[1] to unescape(it.groupValues[2]) }
    }.toList()

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

    /** The text between BEGIN:MSG and END:MSG. */
    internal fun body(bmsg: String): String? {
        val t = bmsg.replace("\r\n", "\n")
        val start = t.indexOf("BEGIN:MSG\n").takeIf { it >= 0 } ?: return null
        val end = t.lastIndexOf("\nEND:MSG").takeIf { it >= start + 9 } ?: return null
        return if (end < start + 10) "" else t.substring(start + 10, end)
    }
}
