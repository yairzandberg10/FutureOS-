package com.future.transfer.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.ByteBuffer
import java.util.TimeZone
import kotlin.concurrent.thread

/** A phone as a car sees it: answers PBAP and MAP in small packets, like real phones do. */
private class FakePhone(private val books: Map<String, String>, private val folders: Map<String, Map<String, String>> = emptyMap()) {
    val toPhone = PipedOutputStream()
    val fromPhone = PipedInputStream(1 shl 20)
    private val din = DataInputStream(PipedInputStream(toPhone, 1 shl 20))
    private val out = PipedOutputStream(fromPhone)

    fun start() = thread(isDaemon = true) {
        var path = listOf<String>()
        var pending = ByteArray(0)
        while (true) {
            val code = runCatching { din.readUnsignedByte() }.getOrNull() ?: return@thread
            val body = ByteArray(din.readUnsignedShort() - 3).also { din.readFully(it) }
            when (code) {
                0x80 -> send(0xA0, byteArrayOf(0x10, 0, 4, 0) + byteArrayOf(0xCB.toByte(), 0, 0, 0, 7))
                0x85 -> {
                    val name = header(body, 2, 0x01).orEmpty()
                    path = if (name.isEmpty()) emptyList() else path + name
                    send(0xA0, ByteArray(0))
                }
                0x81 -> { send(0xA0, ByteArray(0)); return@thread }
                0x83 -> {
                    val name = header(body, 0, 0x01)
                    if (name != null || body.contains(0x42)) {
                        val text = when {
                            path.isEmpty() -> books[name]
                            name.isNullOrEmpty() -> if (offset(body) == 0) folders[path.last()]?.get("") else "<MAP-msg-listing version=\"1.0\"></MAP-msg-listing>"
                            else -> folders[path.last()]?.get(name)
                        }
                        if (text == null) { send(0xC4, ByteArray(0)); continue }
                        pending = text.toByteArray()
                    }
                    val n = minOf(200, pending.size)
                    val last = n == pending.size
                    val part = pending.copyOf(n)
                    pending = pending.copyOfRange(n, pending.size)
                    send(if (last) 0xA0 else 0x90, byteArrayOf(if (last) 0x49 else 0x48) + len(n + 3) + part)
                }
            }
        }
    }

    private fun offset(b: ByteArray): Int {
        var p = 0
        while (p < b.size) {
            val id = b[p].toInt() and 0xFF
            if (id and 0xC0 == 0xC0) { p += 5; continue }
            val l = ByteBuffer.wrap(b, p + 1, 2).short.toInt()
            if (id == 0x4C) { val a = b.copyOfRange(p + 3, p + l); return (a[6].toInt() and 0xFF shl 8) or (a[7].toInt() and 0xFF) }
            p += l
        }
        return 0
    }

    private fun header(b: ByteArray, from: Int, want: Int): String? {
        var p = from
        while (p < b.size) {
            val id = b[p].toInt() and 0xFF
            if (id and 0xC0 == 0xC0) { p += 5; continue }
            val l = ByteBuffer.wrap(b, p + 1, 2).short.toInt()
            if (id == want) return String(b, p + 3, l - 3, Charsets.UTF_16BE).trimEnd('\u0000')
            p += l
        }
        return null
    }

    private fun len(n: Int) = byteArrayOf((n shr 8).toByte(), n.toByte())
    private fun send(code: Int, payload: ByteArray) { out.write(byteArrayOf(code.toByte()) + len(payload.size + 3) + payload); out.flush() }
}

class BluetoothTest {
    private val utc = TimeZone.getTimeZone("UTC")

    @Test fun readsContactsAndCallsLikeACar() {
        val many = (1..60).joinToString("") { "BEGIN:VCARD\r\nVERSION:3.0\r\nN:כהן;דנה$it;;;\r\nFN:דנה$it כהן\r\nTEL;TYPE=CELL:050${1000000 + it}\r\nEND:VCARD\r\n" }
        val phone = FakePhone(mapOf(
            "telecom/pb.vcf" to many,
            "telecom/ich.vcf" to "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:דנה\r\nTEL;TYPE=CELL:0501000001\r\nX-IRMC-CALL-DATETIME;TYPE=RECEIVED:20261224T101500Z\r\nEND:VCARD\r\n",
            "telecom/mch.vcf" to "BEGIN:VCARD\r\nVERSION:2.1\r\nTEL;CELL:0501000002\r\nX-IRMC-CALL-DATETIME;MISSED:20261224T111500Z\r\nEND:VCARD\r\n",
        )).apply { start() }
        val r = PhoneBook.pull(phone.fromPhone, phone.toPhone)
        assertEquals(60, r.contacts.size)
        assertEquals("דנה60 כהן", r.contacts.last().getString("name"))
        assertEquals("0501000060", r.contacts.last().getJSONArray("phones").getJSONObject(0).getString("n"))
        assertEquals(listOf("in", "miss"), r.calls.map { it.getString("t") })
        assertEquals(DateTime.parse("20261224T101500Z"), r.calls[0].getLong("d"))
    }

    @Test fun readsMessages() {
        val msg = "BEGIN:BMSG\r\nVERSION:1.0\r\nBEGIN:BENV\r\nBEGIN:BBODY\r\nCHARSET:UTF-8\r\nLENGTH:40\r\nBEGIN:MSG\r\nשלום, נתראה\r\nבשבע\r\nEND:MSG\r\nEND:BBODY\r\nEND:BENV\r\nEND:BMSG\r\n"
        val phone = FakePhone(emptyMap(), mapOf(
            "inbox" to mapOf(
                "" to "<MAP-msg-listing version=\"1.0\"><msg handle=\"04\" subject=\"a &amp; b\" datetime=\"20261224T090000Z\" sender_addressing=\"0501112222\" type=\"SMS_GSM\" read=\"yes\" /><msg handle=\"05\" datetime=\"20261224T090000Z\" sender_addressing=\"x@y\" type=\"EMAIL\"/></MAP-msg-listing>",
                "04" to msg,
            ),
        )).apply { start() }
        val r = MessageBox.pull(phone.fromPhone, phone.toPhone)
        assertEquals(1, r.size)
        assertEquals("שלום, נתראה\nבשבע", r[0].getString("b"))
        assertEquals("0501112222", r[0].getString("a"))
        assertEquals("in", r[0].getString("t"))
    }

    @Test fun oldNokiaCard() {
        val c = VCard.contacts("BEGIN:VCARD\nVERSION:2.1\nN;ENCODING=QUOTED-PRINTABLE;CHARSET=UTF-8:=D7=9C=D7=95=D7=99;=\n=D7=99=D7=95=D7=A1=D7=99\nTEL;HOME;VOICE:021234567\nTEL;CELL:+972521234567\nBDAY:19900131\nEND:VCARD\nBEGIN:VCARD\nVERSION:2.1\nN:;\nEND:VCARD\n")
        assertEquals(1, c.size)
        assertEquals("יוסי לוי", c[0].getString("name"))
        assertEquals("1990-01-31", c[0].getString("bday"))
        assertEquals(listOf("home", "mobile"), (0..1).map { c[0].getJSONArray("phones").getJSONObject(it).getString("t") })
    }

    @Test fun iPhoneCardWithFoldingAndLabels() {
        val c = VCard.contacts("BEGIN:VCARD\r\nVERSION:3.0\r\nN:Levi;Ada;;Dr.;\r\nFN:Dr. Ada\r\n  Levi\r\nitem1.TEL;type=pref:03-555\\;12\r\nitem1.X-ABLabel:Desk\r\nORG:Future\\, Inc;R&D\r\nNOTE:line\\nnext\r\nEND:VCARD\r\n")
        assertEquals("Dr. Ada Levi", c[0].getString("name"))
        assertEquals("Future, Inc, R&D", c[0].getString("org"))
        assertEquals("line\nnext", c[0].getString("note"))
        assertEquals("other", c[0].getJSONArray("phones").getJSONObject(0).getString("t"))
    }

    @Test fun times() {
        assertEquals(0L, DateTime.parse("19700101T000000", utc))
        assertEquals(DateTime.parse("20261224T100000Z"), DateTime.parse("20261224T120000+0200"))
        assertTrue(DateTime.parse("yesterday") == null)
    }
}
