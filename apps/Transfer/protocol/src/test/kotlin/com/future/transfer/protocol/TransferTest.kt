package com.future.transfer.protocol

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class TransferTest {
    @get:Rule val tmp = TemporaryFolder()

    private val code = "ABCDEFGHJKLMNPQR"
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

    private fun zip(vararg names: String): ByteArray = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> names.forEach { z.putNextEntry(ZipEntry(it)); z.write("x".toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private class Files(val files: Map<String, List<Pair<String, ByteArray?>>>, val items: Map<String, JSONArray> = emptyMap()) : DataSource {
        var onOpen: (String) -> Unit = {}
        override fun items(kind: String) = sequenceOf(items.getValue(kind))
        override fun files(kind: String) = sequenceOf(files.getValue(kind).mapIndexed { i, (n, b) -> FileMeta(i, n, (b?.size ?: 5).toLong(), 1000L, "$kind/$n") })
        override fun open(kind: String, file: FileMeta): InputStream? {
            onOpen(file.name)
            return files.getValue(kind)[file.id].second?.let { ByteArrayInputStream(it) }
        }
    }

    private fun <A, B> both(server: (Socket) -> A, client: (Socket) -> B): Pair<Result<A>, Result<B>> =
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { ss ->
            val a = CompletableFuture.supplyAsync { runCatching { ss.accept().use { it.soTimeout = 20_000; server(it) } } }
            val b = runCatching { Socket(ss.inetAddress, ss.localPort).use { it.soTimeout = 20_000; client(it) } }
            a.get(30, TimeUnit.SECONDS) to b
        }

    private fun transfer(source: DataSource, sink: DataSink, kinds: List<String>) = both(
        { s -> SecureChannel.server(s.getInputStream(), s.getOutputStream(), code).use { ReceiverSession(it, sink).run() } },
        { s ->
            SecureChannel.client(s.getInputStream(), s.getOutputStream(), code).use { ch ->
                SenderSession(ch, source).run(JSONObject().put("device", "Test")) { kinds.map { Part(it, 1) } }
            }
        },
    )

    @Test fun movesItemsAndFiles() {
        val big = jpeg + Random(1).nextBytes(3_000_000)
        val contacts = JSONArray().put(JSONObject().put("name", "רות מזרחי").put("phones", JSONArray().put(JSONObject().put("n", "0541112233"))))
        val sink = FolderSink(tmp.root)
        val src = Files(mapOf(Kinds.PHOTOS to listOf("a.jpg" to big, "ב.jpg" to jpeg)), mapOf(Kinds.CONTACTS to contacts))
        val (r, s) = transfer(src, sink, listOf(Kinds.PHOTOS, Kinds.CONTACTS))
        assertEquals(Tally(added = 1), r.getOrThrow()[Kinds.CONTACTS])
        assertEquals(Tally(added = 2), s.getOrThrow()[Kinds.PHOTOS])
        assertEquals(listOf(Kinds.CONTACTS, Kinds.PHOTOS), r.getOrThrow().keys.toList())
        assertArrayEquals(big, tmp.root.resolve("photos/a.jpg").readBytes())
        assertEquals("רות מזרחי", sink.items.getValue(Kinds.CONTACTS).getJSONObject(0).getString("name"))
        assertEquals("Test", sink.hello!!.getString("device"))
        // A second run adds nothing and sends no file again.
        val opened = ArrayList<String>()
        src.onOpen = { opened += it }
        val (_, again) = transfer(src, sink, listOf(Kinds.PHOTOS, Kinds.CONTACTS))
        assertEquals(Tally(existing = 2), again.getOrThrow()[Kinds.PHOTOS])
        assertEquals(Tally(existing = 1), again.getOrThrow()[Kinds.CONTACTS])
        assertTrue(opened.isEmpty())
    }

    @Test fun refusesAppsHoweverTheyAreNamed() {
        val apk = zip("AndroidManifest.xml", "classes.dex")
        val sink = FolderSink(tmp.root)
        val src = Files(mapOf(
            Kinds.DOCS to listOf(
                "app.apk" to apk, "renamed.docx" to apk, "good.docx" to zip("word/document.xml"), "nested.xlsx" to zip("xl/a.xml", "embedded/evil.apk"),
                "note.txt" to "שלום".toByteArray(), "fake.pdf" to "MZxxxx".toByteArray(), "page.html" to "<html>".toByteArray(),
            ),
            Kinds.PHOTOS to listOf("glued.jpg" to jpeg + apk, "renamed.jpg" to apk, "ok.jpg" to jpeg),
        ))
        val (r, _) = transfer(src, sink, listOf(Kinds.DOCS, Kinds.PHOTOS))
        assertEquals(listOf("docs/good.docx", "docs/note.txt", "photos/ok.jpg"), sink.saved.sorted())
        assertEquals(Tally(added = 2, refused = 5), r.getOrThrow()[Kinds.DOCS])
        assertEquals(Tally(added = 1, refused = 2), r.getOrThrow()[Kinds.PHOTOS])
        assertTrue(tmp.root.walk().none { it.name.endsWith(".part") })
    }

    @Test fun aFileThatCantBeReadDoesNotStopTheRest() {
        val sink = FolderSink(tmp.root)
        val src = Files(mapOf(Kinds.PHOTOS to listOf("gone.jpg" to null, "ok.jpg" to jpeg)))
        val (_, s) = transfer(src, sink, listOf(Kinds.PHOTOS))
        assertEquals(Tally(added = 1, failed = 1), s.getOrThrow()[Kinds.PHOTOS])
    }

    @Test fun aNameCantLeaveItsFolder() {
        val sink = FolderSink(tmp.newFolder("in"))
        transfer(Files(mapOf(Kinds.PHOTOS to listOf("../../evil.jpg" to jpeg))), sink, listOf(Kinds.PHOTOS))
        assertEquals(listOf("photos/evil.jpg"), sink.saved)
        assertEquals("", FileGuard.safeFolder(".."))
        assertEquals("b.jpg", FileGuard.safeName("a\\b.jpg"))
    }

    @Test fun fullPhoneRefusesInsteadOfFilling() {
        val sink = FolderSink(tmp.root).apply { free = ReceiverSession.RESERVE + 10 }
        val (_, s) = transfer(Files(mapOf(Kinds.PHOTOS to listOf("a.jpg" to jpeg + ByteArray(100), "b.jpg" to jpeg))), sink, listOf(Kinds.PHOTOS))
        assertEquals(Tally(added = 1, refused = 1), s.getOrThrow()[Kinds.PHOTOS])
    }

    @Test fun kindsTheNewPhoneDidNotAcceptAreNotSent() {
        val sink = FolderSink(tmp.root, accepts = listOf(Kinds.PHOTOS))
        val (r, _) = transfer(Files(mapOf(Kinds.PHOTOS to listOf("a.jpg" to jpeg))), sink, listOf(Kinds.PHOTOS, Kinds.SMS))
        assertEquals(setOf(Kinds.PHOTOS), r.getOrThrow().keys)
    }

    @Test fun wrongCodeIsRefusedOnBothSides() {
        val (server, client) = both(
            { s -> SecureChannel.server(s.getInputStream(), s.getOutputStream(), code) },
            { s -> SecureChannel.client(s.getInputStream(), s.getOutputStream(), "BBCDEFGHJKLMNPQR") },
        )
        assertTrue(client.exceptionOrNull() is WrongCodeException)
        assertTrue("${server.exceptionOrNull()}", server.exceptionOrNull() is IOException)
    }

    @Test fun nothingReadableOnTheLineAndTamperingIsCaught() {
        val (server, _) = both(
            { s ->
                val ch = SecureChannel.server(s.getInputStream(), s.getOutputStream(), code)
                ch.expect("hello")
            },
            { s ->
                val wire = ByteArrayOutputStream()
                val tap = object : java.io.OutputStream() {
                    var flip = false
                    override fun write(b: Int) = throw UnsupportedOperationException()
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        val copy = b.copyOfRange(off, off + len)
                        wire.write(copy)
                        if (flip) copy[copy.size - 1] = (copy.last() + 1).toByte()
                        s.getOutputStream().write(copy)
                    }
                }
                val ch = SecureChannel.client(s.getInputStream(), tap, code)
                tap.flip = true
                ch.sendJson(JSONObject().put("t", "hello").put("secret", "plain-text-secret"))
                assertFalse(String(wire.toByteArray(), Charsets.ISO_8859_1).contains("plain-text-secret"))
                assertFalse(String(wire.toByteArray(), Charsets.ISO_8859_1).contains(code))
            },
        )
        assertTrue("${server.exceptionOrNull()}", server.exceptionOrNull() is java.security.GeneralSecurityException)
    }

    @Test fun usbTransfersNeverEndOnAFullPacket() {
        val queue = java.util.ArrayDeque<ByteArray>()
        val out = UsbPackets.Output { b, n -> assertTrue(n % 512 != 0 && n <= 16_384); queue.add(b.copyOf(n)) }
        val sent = Random(2).nextBytes(100_000)
        var p = 0
        for (n in listOf(1, 510, 509, 511, 1022, 16_381, 16_382, 40_000)) { out.write(sent, p, n); p += n }
        val input = UsbPackets.Input { b -> queue.poll()?.let { System.arraycopy(it, 0, b, 0, it.size); it.size } ?: -1 }
        assertArrayEquals(sent.copyOf(p), input.readBytes())
    }

    /** The iPhone app has the same test with the same numbers (ProtocolTests.swift). */
    @Test fun keyVectors() {
        val got = SecureChannel.deriveForTest(ByteArray(32) { it.toByte() }, code, Crypto.sha256("transcript".toByteArray())).map { it.toHex() }
        assertEquals(VECTORS, got)
    }

    @Test fun pairingLinkRoundTrip() {
        val link = PairingLink(listOf("192.168.1.5", "192.168.49.1"), 47800, code, "Android Share & 12", "p+a s=s")
        assertEquals(link, PairingLink.parse(link.encode()))
        assertNull(PairingLink.parse("https://example.com"))
        assertNull(PairingLink.parse("futurephone://transfer?v=1&h=a/../b&p=47800&c=$code"))
        assertEquals(code, PairingCode.normalize("abcd efgh-jklm npqr"))
        assertNull(PairingCode.normalize("ABCD"))
        assertNotNull(PairingCode.normalize(PairingCode.generate()))
    }

    companion object {
        val VECTORS = listOf(
            "7d98a2aec21b32ddd3de5b006cec16bed653577e97d56dc6efc1e1f31664fb94", "08d9e2ac29bcd374a705a9277b4e1942fc1228ffc93246abc29199be659117b3", "6bada2213bba6e4859dee9f256dcf1aebb90a73c771b119d06f8c92b70e3b438", "d4cf7f426d651b7c9b92baabfdd7fc8c6d8c94d024bd1020fe8dc63901beac1d",
        )
    }
}
