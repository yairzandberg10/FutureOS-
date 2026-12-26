package com.future.setup.receive

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.util.Log
import com.future.transfer.protocol.PairingCode
import com.future.transfer.protocol.PairingLink
import com.future.transfer.protocol.Part
import com.future.transfer.protocol.ReceiverSession
import com.future.transfer.protocol.SecureChannel
import com.future.transfer.protocol.Tally
import com.future.transfer.protocol.WrongCodeException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * The new phone's side of a move. One at a time, and outside the screen: closing the lid or getting a
 * call doesn't stop it. Every route ends in the same [PhoneSink].
 */
object Receiver {
    enum class Problem { DISCONNECTED, NO_ROUTE, NO_BLUETOOTH, REFUSED, NO_CABLE, NOTHING, NOT_ALLOWED }

    sealed interface State {
        data object Idle : State
        /** Waiting for the app on the old phone. [link] is what the QR holds, null while the network comes up. */
        data class Waiting(val link: PairingLink?, val hotspot: Boolean, val wrongCode: Boolean = false) : State
        /** A cable is wanted. [step] says what the old phone has to do now. */
        data class Cable(val step: UsbLink.Step) : State
        data class Running(val from: String, val parts: List<Part>, val current: String, val done: Map<String, Tally>, val bytes: Map<String, Long>) : State
        data class Done(val result: Map<String, Tally>) : State
        data class Failed(val problem: Problem, val done: Map<String, Tally>) : State
    }

    private const val TAG = "Receiver"
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** What the current job holds open. Closing it is how a person's "cancel" reaches a blocked read. */
    private var job: Job? = null

    private class Job : Closeable {
        private val held = ArrayList<Closeable>()
        @Volatile var cancelled = false
        @Synchronized fun <T : Closeable> hold(c: T): T { if (cancelled) c.close() else held += c; return c }
        @Synchronized override fun close() {
            cancelled = true
            held.asReversed().forEach { runCatching { it.close() } }
            held.clear()
        }
    }

    val busy: Boolean get() = _state.value is State.Running

    private fun start(context: Context, first: State, work: (Context, Job) -> Unit) {
        val app = context.applicationContext
        cancel()
        val mine = Job()
        synchronized(this) { job = mine }
        _state.value = first
        app.startForegroundService(Intent(app, ReceiverService::class.java))
        thread(name = "receiver") {
            try {
                work(app, mine)
            } catch (e: Throwable) {
                Log.w(TAG, "move stopped: ${e.javaClass.simpleName}")
                if (!mine.cancelled) fail(when (e) { is RouteException -> e.problem; is SecurityException -> Problem.NOT_ALLOWED; else -> Problem.DISCONNECTED })
            } finally {
                mine.close()
                synchronized(this) { if (job === mine) job = null }
                // The service ends itself when nothing waits or runs any more (ReceiverService).
            }
        }
    }

    class RouteException(val problem: Problem) : java.io.IOException(problem.name)

    private fun fail(problem: Problem) {
        val done = (_state.value as? State.Running)?.done.orEmpty()
        _state.value = State.Failed(problem, done)
    }

    fun cancel() {
        synchronized(this) { job.also { job = null } }?.close()
        if (_state.value !is State.Idle) _state.value = State.Idle
    }

    /** After the result was read. */
    fun clear() { if (_state.value is State.Done || _state.value is State.Failed) _state.value = State.Idle }

    // ---------- the app on the old phone, over Wi-Fi ----------

    /** [ownNetwork]: the phone opens a network of its own, for when there's no Wi-Fi that both phones share. */
    fun waitForApp(context: Context, ownNetwork: Boolean) = start(context, State.Waiting(null, ownNetwork)) { app, job ->
        val code = PairingCode.generate()
        val net = LocalNetwork(app)
        val hotspot = if (ownNetwork) job.hold(net.openHotspot() ?: throw RouteException(Problem.NO_ROUTE)) else null
        val server = job.hold(runCatching { ServerSocket(PairingLink.DEFAULT_PORT) }.getOrElse { ServerSocket(0) })
        var hosts = emptyList<String>()
        // The address of a network that was just opened can take a moment.
        for (i in 0 until 20) {
            hosts = net.addresses()
            if (hosts.isNotEmpty() || job.cancelled) break
            Thread.sleep(250)
        }
        if (hosts.isEmpty()) throw RouteException(Problem.NO_ROUTE)
        val link = PairingLink(hosts, server.localPort, code, hotspot?.ssid, hotspot?.password)
        runCatching { job.hold(net.announce(server.localPort)) }
        if (!job.cancelled) _state.value = State.Waiting(link, ownNetwork)
        // Whoever connects without the code is dropped, and the wait goes on.
        while (!job.cancelled) {
            val socket = server.accept()
            socket.soTimeout = 15_000
            socket.tcpNoDelay = true
            val channel = try {
                SecureChannel.server(socket.getInputStream().buffered(1 shl 16), socket.getOutputStream(), code)
            } catch (e: Exception) {
                runCatching { socket.close() }
                if (e is WrongCodeException) _state.value = State.Waiting(link, ownNetwork, wrongCode = true)
                // Slows down anyone who tries codes one after another.
                Thread.sleep(1000)
                continue
            }
            socket.soTimeout = 120_000
            job.hold(socket)
            receive(app, job, channel)
            return@start
        }
    }

    // ---------- cable ----------

    /** With the app on the old phone everything moves; without it, photos and files. */
    fun waitForCable(context: Context, withApp: Boolean) = start(context, State.Cable(UsbLink.Step.CONNECT)) { app, job ->
        val usb = job.hold(UsbLink(app) { job.cancelled })
        val onStep = { step: UsbLink.Step -> if (!job.cancelled) _state.value = State.Cable(step) }
        if (withApp) {
            val code = PairingCode.generate()
            val (input, output) = usb.openApp(code, onStep)
            receive(app, job, SecureChannel.server(input, output, code))
        } else {
            val mtp = usb.openFiles(onStep)
            local(app, job, usb.phoneName) { sink, progress -> MtpImport(mtp, sink, progress) { job.cancelled }.run() }
        }
    }

    // ---------- no app at all ----------

    fun fromBluetooth(context: Context, device: BluetoothDevice, name: String) = start(context, running(name)) { app, job ->
        local(app, job, name) { sink, progress -> BluetoothImport(app, device, sink, progress) { job.hold(it) }.run() }
    }

    fun fromSim(context: Context) = start(context, running("SIM")) { app, job ->
        local(app, job, "SIM") { sink, progress -> ContactFiles.fromSim(app, sink, progress) }
    }

    fun fromContactFiles(context: Context) = start(context, running("vCard")) { app, job ->
        local(app, job, "vCard") { sink, progress -> ContactFiles.fromFiles(sink, progress) }
    }

    private fun running(from: String) = State.Running(from, emptyList(), "", emptyMap(), emptyMap())

    /** Shared by the routes where this phone reads and the old one only answers. */
    fun interface Progress {
        fun report(kind: String, tally: Tally, bytes: Long)
    }

    private fun local(app: Context, job: Job, from: String, work: (PhoneSink, Progress) -> Unit) {
        _state.value = running(from)
        PhoneSink(app, Track(job)).use { sink -> work(sink, Track(job)) }
        if (job.cancelled) return
        val done = (_state.value as? State.Running)?.done.orEmpty()
        if (done.values.sumOf { it.total } == 0) throw RouteException(Problem.NOTHING)
        _state.value = State.Done(done)
    }

    private fun receive(app: Context, job: Job, channel: SecureChannel) {
        _state.value = running("")
        PhoneSink(app, Track(job)).use { sink ->
            val done = ReceiverSession(channel, sink).run()
            if (!job.cancelled) _state.value = State.Done(done)
        }
    }

    private class Track(private val job: Job) : PhoneSink.Listener, Progress {
        private fun update(change: (State.Running) -> State.Running) {
            if (job.cancelled) throw java.io.InterruptedIOException()
            (_state.value as? State.Running)?.let { _state.value = change(it) }
        }
        override fun onHello(name: String) = update { it.copy(from = name) }
        override fun onPlan(parts: List<Part>) = update { it.copy(parts = parts) }
        override fun onProgress(kind: String, tally: Tally, bytes: Long) = update { it.copy(current = kind, done = it.done + (kind to tally), bytes = it.bytes + (kind to bytes)) }
        override fun report(kind: String, tally: Tally, bytes: Long) = onProgress(kind, tally, bytes)
    }
}
