package com.future.transfer.protocol

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/*
 * The conversation, old phone (sender) on the left:
 *
 *   hello      ->                 who I am
 *              <- welcome         the new phone's name, free space and what it accepts
 *   plan       ->                 what is coming, with counts
 *              <- go
 *   data       ->                 a batch of contacts / calls / messages / events / settings
 *              <- data_ok         how many were new, how many were already there
 *   offer      ->                 a batch of file names
 *              <- want            which of them are missing here
 *   file, DATA*, eof  ->          each wanted file, eof carries its SHA-256
 *   batch_end  ->
 *              <- batch_ok       which files were saved
 *   bye        ->
 *              <- summary
 */

/** Where the sender's data comes from: the companion apps implement this over the phone's own databases. */
interface DataSource {
    /** Batches of JSON records of an [Kinds.ITEMS] kind. */
    fun items(kind: String): Sequence<JSONArray>
    /** Batches of files of a [Kinds.FILES] kind. */
    fun files(kind: String): Sequence<List<FileMeta>>
    fun open(kind: String, file: FileMeta): InputStream?
}

/** Where the data lands: the Setup app implements this over the new phone's databases. */
interface DataSink {
    val accepts: List<String>
    fun welcome(): JSONObject
    fun onHello(from: JSONObject) {}
    fun onPlan(parts: List<Part>) {}
    /** Adds what is missing. Never changes or deletes what is already on the phone. */
    fun addItems(kind: String, items: JSONArray): Tally
    fun has(kind: String, file: FileMeta): Boolean
    fun freeBytes(): Long
    fun create(kind: String, file: FileMeta): Incoming
    fun onProgress(kind: String, tally: Tally, bytes: Long) {}
    fun onDone(summary: Map<String, Tally>) {}

    /** A file being written. Nothing sees it before [commit]. */
    interface Incoming {
        fun write(frame: SecureChannel.Frame)
        /** The bytes written so far, for [FileGuard.contentAllowed]. */
        fun content(): FileGuard.Source
        fun commit()
        fun abort()
    }
}

class SenderSession(private val channel: SecureChannel, private val source: DataSource) {
    interface Listener {
        fun onConnected(newPhone: String, accepts: Set<String>) {}
        fun onKind(kind: String) {}
        fun onProgress(kind: String, tally: Tally, sentBytes: Long) {}
    }

    @Volatile var cancelled = false

    /** [chooseParts] runs after the new phone said what it accepts, and returns what the person chose to move. */
    fun run(hello: JSONObject, listener: Listener = object : Listener {}, chooseParts: (JSONObject) -> List<Part>): Map<String, Tally> {
        channel.sendJson(JSONObject(hello.toString()).put("t", "hello").put("v", 1))
        val welcome = channel.expect("welcome")
        val accepts = welcome.getJSONArray("accepts").let { a -> (0 until a.length()).map(a::getString) }.toSet()
        listener.onConnected(welcome.optString("name"), accepts)
        val parts = chooseParts(welcome).filter { it.kind in accepts }.sortedBy { Kinds.ORDER.indexOf(it.kind) }
        channel.sendJson(
            JSONObject().put("t", "plan").put("parts", JSONArray().apply {
                parts.forEach { put(JSONObject().put("k", it.kind).put("n", it.count).put("b", it.bytes)) }
            })
        )
        channel.expect("go")
        val done = LinkedHashMap<String, Tally>()
        for (part in parts) {
            listener.onKind(part.kind)
            done[part.kind] = if (part.kind in Kinds.ITEMS) sendItems(part.kind, listener) else sendFiles(part.kind, listener)
        }
        channel.sendJson(JSONObject().put("t", "bye"))
        channel.expect("summary")
        return done
    }

    private fun check() { if (cancelled) throw IOException("cancelled") }

    private fun sendItems(kind: String, listener: Listener): Tally {
        var tally = Tally()
        for (batch in source.items(kind)) {
            check()
            if (batch.length() == 0) continue
            channel.sendJson(JSONObject().put("t", "data").put("k", kind).put("items", batch))
            tally += Tally.from(channel.expect("data_ok"))
            listener.onProgress(kind, tally, 0)
        }
        return tally
    }

    private fun sendFiles(kind: String, listener: Listener): Tally {
        var tally = Tally()
        var bytes = 0L
        val buffer = ByteArray(SecureChannel.FILE_CHUNK)
        for (batch in source.files(kind)) {
            check()
            if (batch.isEmpty()) continue
            channel.sendJson(
                JSONObject().put("t", "offer").put("k", kind).put("files", JSONArray().apply { batch.forEach { put(it.toJson()) } })
            )
            val want = channel.expect("want")
            tally += Tally(existing = want.optInt("existing"), refused = want.optInt("refused"))
            val ids = want.getJSONArray("ids")
            val byId = batch.associateBy { it.id }
            for (i in 0 until ids.length()) {
                check()
                val file = byId[ids.getInt(i)] ?: continue
                channel.sendJson(JSONObject().put("t", "file").put("id", file.id))
                val sha = MessageDigest.getInstance("SHA-256")
                var ok = false
                try {
                    source.open(kind, file)?.use { stream ->
                        while (true) {
                            check()
                            val n = stream.read(buffer)
                            if (n < 0) break
                            if (n == 0) continue
                            sha.update(buffer, 0, n)
                            channel.send(SecureChannel.DATA, buffer, 0, n)
                            bytes += n
                            listener.onProgress(kind, tally, bytes)
                        }
                        ok = true
                    }
                } catch (e: SourceException) {
                    ok = false // this one file can't be read; the rest go on
                }
                channel.sendJson(
                    if (ok) JSONObject().put("t", "eof").put("id", file.id).put("sha", sha.digest().toHex())
                    else JSONObject().put("t", "eof").put("id", file.id).put("abort", true)
                )
            }
            channel.sendJson(JSONObject().put("t", "batch_end"))
            val r = channel.expect("batch_ok")
            tally += Tally(added = r.optInt("added"), refused = r.optInt("refused"), failed = r.optInt("failed"))
            listener.onProgress(kind, tally, bytes)
        }
        return tally
    }
}

/** Wrap read errors of the source file in this, so they aren't taken for a broken connection. */
class SourceException(cause: Throwable) : IOException(cause)

class ReceiverSession(private val channel: SecureChannel, private val sink: DataSink) {
    /** Returns what arrived per kind. Throws if the connection drops; what was already saved stays. */
    fun run(): Map<String, Tally> {
        val hello = channel.expect("hello")
        sink.onHello(hello)
        channel.sendJson(
            sink.welcome().put("t", "welcome").put("v", 1).put("free", sink.freeBytes())
                .put("accepts", JSONArray(sink.accepts))
        )
        val plan = channel.expect("plan").getJSONArray("parts")
        sink.onPlan(
            (0 until plan.length()).map { plan.getJSONObject(it) }
                .filter { it.optString("k") in sink.accepts }
                .map { Part(it.getString("k"), it.optInt("n"), it.optLong("b")) }
        )
        channel.sendJson(JSONObject().put("t", "go"))
        val done = LinkedHashMap<String, Tally>()
        val bytes = HashMap<String, Long>()
        fun add(kind: String, t: Tally) {
            val now = (done[kind] ?: Tally()) + t
            done[kind] = now
            sink.onProgress(kind, now, bytes[kind] ?: 0)
        }
        while (true) {
            val m = channel.expect("data", "offer", "bye")
            when (m.getString("t")) {
                "bye" -> {
                    channel.sendJson(JSONObject().put("t", "summary").put("parts", JSONObject().apply { done.forEach { (k, v) -> put(k, v.toJson()) } }))
                    sink.onDone(done)
                    return done
                }
                "data" -> {
                    val kind = kind(m, Kinds.ITEMS)
                    val items = m.getJSONArray("items")
                    val t = try { sink.addItems(kind, items) } catch (e: Exception) { Tally(failed = items.length()) }
                    channel.sendJson(t.toJson().put("t", "data_ok"))
                    add(kind, t)
                }
                "offer" -> {
                    val kind = kind(m, Kinds.FILES)
                    receiveBatch(kind, m.getJSONArray("files"), { add(kind, it) }) { n ->
                        bytes[kind] = (bytes[kind] ?: 0) + n
                        sink.onProgress(kind, done[kind] ?: Tally(), bytes[kind]!!)
                    }
                }
            }
        }
    }

    private fun kind(m: JSONObject, allowed: List<String>): String {
        val k = m.optString("k")
        if (k !in allowed || k !in sink.accepts) throw ProtocolException("kind $k is not accepted")
        return k
    }

    private fun receiveBatch(kind: String, offered: JSONArray, add: (Tally) -> Unit, onBytes: (Int) -> Unit) {
        if (offered.length() > MAX_BATCH) throw ProtocolException("batch too large")
        val files = (0 until offered.length()).map { FileMeta.from(offered.getJSONObject(it)) }
            .map { it.copy(name = FileGuard.safeName(it.name), folder = FileGuard.safeFolder(it.folder)) }
        val want = LinkedHashMap<Int, FileMeta>()
        var existing = 0
        var refused = 0
        var room = sink.freeBytes() - RESERVE
        for (f in files) {
            when {
                !FileGuard.nameAllowed(kind, f.name) -> refused++
                sink.has(kind, f) -> existing++
                f.size > room -> refused++
                else -> { want[f.id] = f; room -= maxOf(0L, f.size) }
            }
        }
        channel.sendJson(JSONObject().put("t", "want").put("ids", JSONArray(want.keys.toList())).put("existing", existing).put("refused", refused))
        add(Tally(existing = existing, refused = refused))
        var added = 0
        var turnedAway = 0
        var failed = 0
        while (true) {
            val m = channel.expect("file", "batch_end")
            if (m.getString("t") == "batch_end") break
            val file = want.remove(m.getInt("id")) ?: throw ProtocolException("a file that wasn't asked for")
            when (receiveFile(kind, file, onBytes)) {
                Saved.OK -> { added++; add(Tally(added = 1)) }
                Saved.REFUSED -> { turnedAway++; add(Tally(refused = 1)) }
                Saved.FAILED -> { failed++; add(Tally(failed = 1)) }
            }
        }
        channel.sendJson(JSONObject().put("t", "batch_ok").put("added", added).put("refused", turnedAway).put("failed", failed))
    }

    private enum class Saved { OK, REFUSED, FAILED }

    private fun receiveFile(kind: String, file: FileMeta, onBytes: (Int) -> Unit): Saved {
        // A file that can't be written is read to its end anyway, so the conversation stays in step.
        var out: DataSink.Incoming? = try { sink.create(kind, file) } catch (e: Exception) { null }
        val sha = MessageDigest.getInstance("SHA-256")
        var size = 0L
        var kept = false
        try {
            while (true) {
                val frame = channel.receive()
                if (frame.type == SecureChannel.DATA) {
                    size += frame.size
                    frame.update(sha)
                    if (out != null && (size > MAX_FILE || (size % (64L * 1024 * 1024) < frame.size && sink.freeBytes() < RESERVE))) {
                        out.abort(); out = null
                    }
                    try { out?.write(frame) } catch (e: Exception) { out?.abort(); out = null }
                    onBytes(frame.size)
                    continue
                }
                val end = frame.json()
                if (end.optString("t") != "eof" || end.optInt("id") != file.id) throw ProtocolException("expected the end of the file")
                val target = out ?: return Saved.FAILED
                if (end.optBoolean("abort") || end.optString("sha") != sha.digest().toHex() || (file.size >= 0 && file.size != size)) return Saved.FAILED
                if (!FileGuard.contentAllowed(kind, file.name, target.content())) return Saved.REFUSED
                return try {
                    target.commit()
                    kept = true
                    Saved.OK
                } catch (e: Exception) {
                    Saved.FAILED
                }
            }
        } finally {
            if (!kept) runCatching { out?.abort() }
        }
    }

    companion object {
        const val MAX_BATCH = 500
        /** Always left free, so the phone itself keeps working. */
        const val RESERVE = 500L * 1024 * 1024
        const val MAX_FILE = 32L * 1024 * 1024 * 1024
    }
}
