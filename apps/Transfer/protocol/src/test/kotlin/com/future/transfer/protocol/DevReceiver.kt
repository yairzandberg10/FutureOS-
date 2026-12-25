package com.future.transfer.protocol

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.ServerSocket
import kotlin.system.exitProcess

/** Writes everything that arrives into a folder. Used by the tests and by CI against the iPhone app. */
class FolderSink(private val dir: File, override val accepts: List<String> = Kinds.ORDER) : DataSink {
    val items = HashMap<String, JSONArray>()
    val saved = ArrayList<String>()
    var hello: JSONObject? = null
    var free = 50L * 1024 * 1024 * 1024

    override fun welcome() = JSONObject().put("name", "Future Phone")
    override fun onHello(from: JSONObject) { hello = from }
    override fun addItems(kind: String, items: JSONArray): Tally {
        val all = this.items.getOrPut(kind) { JSONArray() }
        val known = (0 until all.length()).map { all.get(it).toString() }.toHashSet()
        var added = 0
        for (i in 0 until items.length()) if (known.add(items.get(i).toString())) { all.put(items.get(i)); added++ }
        File(dir, "$kind.json").writeText(all.toString(1))
        return Tally(added = added, existing = items.length() - added)
    }
    private fun target(kind: String, f: FileMeta) = File(File(File(dir, kind), f.folder), f.name)
    override fun has(kind: String, file: FileMeta) = target(kind, file).exists()
    override fun freeBytes() = free
    override fun create(kind: String, file: FileMeta): DataSink.Incoming {
        val tmp = File(dir, "incoming-${file.id}.part")
        val raf = RandomAccessFile(tmp, "rw").apply { setLength(0) }
        val out = object : java.io.OutputStream() {
            override fun write(b: Int) = raf.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = raf.write(b, off, len)
        }
        return object : DataSink.Incoming {
            override fun write(frame: SecureChannel.Frame) = frame.writeTo(out)
            override fun content() = object : FileGuard.Source {
                override val size get() = raf.length()
                override fun read(position: Long, buffer: ByteArray): Int { raf.seek(position); raf.readFully(buffer); return buffer.size }
            }
            override fun commit() {
                raf.close()
                val t = target(kind, file).apply { parentFile.mkdirs() }
                check(tmp.renameTo(t))
                saved += "$kind/${file.name}"
            }
            override fun abort() { raf.close(); tmp.delete() }
        }
    }
}

fun main(args: Array<String>) {
    val (port, code, out) = args
    val dir = File(out).apply { mkdirs() }
    ServerSocket(port.toInt()).use { server ->
        println("waiting on $port")
        server.soTimeout = 15 * 60_000
        server.accept().use { s ->
            s.soTimeout = 5 * 60_000
            val sink = FolderSink(dir)
            val done = SecureChannel.server(s.getInputStream(), s.getOutputStream(), PairingCode.normalize(code)!!).use { ReceiverSession(it, sink).run() }
            val summary = JSONObject().put("hello", sink.hello).put("saved", JSONArray(sink.saved))
                .put("parts", JSONObject().apply { done.forEach { (k, v) -> put(k, v.toJson()) } })
            File(dir, "summary.json").writeText(summary.toString(1))
            println(summary.toString(1))
        }
    }
    exitProcess(0)
}
