package com.future.transfer

import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.os.Build
import android.os.SystemClock
import com.future.transfer.data.PhoneData
import com.future.transfer.net.Connector
import com.future.transfer.net.Line
import com.future.transfer.net.NotFoundException
import com.future.transfer.protocol.PairingLink
import com.future.transfer.protocol.Part
import com.future.transfer.protocol.SecureChannel
import com.future.transfer.protocol.SenderSession
import com.future.transfer.protocol.Tally
import com.future.transfer.protocol.WrongCodeException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import kotlin.concurrent.thread

/** One transfer at a time. Runs outside the screen, so turning the screen off or leaving the app doesn't stop it. */
object Transfer {
    enum class Problem { NOT_FOUND, WRONG_CODE, DISCONNECTED }

    sealed interface State {
        data object Idle : State
        data object Connecting : State
        data class Running(val newPhone: String, val parts: List<Part>, val current: String, val done: Map<String, Tally>, val bytes: Map<String, Long>) : State
        data class Done(val result: Map<String, Tally>) : State
        data class Failed(val problem: Problem, val done: Map<String, Tally>) : State
    }

    private val mutable = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutable

    @Volatile private var session: SenderSession? = null
    @Volatile private var line: Line? = null
    @Volatile private var run = 0

    fun reset() { mutable.value = State.Idle }

    fun cancel() {
        run++
        session?.cancelled = true
        thread { line?.close() }
        mutable.value = State.Idle
    }

    fun start(context: Context, link: PairingLink, kinds: List<String>) =
        start(context, kinds) { connector -> connector.open(link) to link.code }

    fun start(context: Context, accessory: UsbAccessory, kinds: List<String>) =
        start(context, kinds) { connector -> connector.open(accessory) }

    /** The code was typed: with an address if there is one, otherwise every new phone on this network is tried. */
    fun start(context: Context, code: String, address: String?, kinds: List<String>) = start(context, kinds) { connector ->
        if (!address.isNullOrBlank()) {
            connector.open(PairingLink(listOf(address.substringBefore(':')), address.substringAfter(':', "").toIntOrNull() ?: PairingLink.DEFAULT_PORT, code)) to code
        } else {
            connector.discover().firstNotNullOfOrNull { (host, port) ->
                runCatching { connector.open(PairingLink(listOf(host), port, code)) }.getOrNull()
            }?.let { it to code } ?: throw NotFoundException()
        }
    }

    private fun start(context: Context, kinds: List<String>, connect: (Connector) -> Pair<Line, String>) {
        val app = context.applicationContext
        val mine = ++run
        mutable.value = State.Connecting
        val service = Intent(app, TransferService::class.java)
        if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(service) else app.startService(service)
        thread(name = "transfer") {
            val data = PhoneData(app)
            var last = State.Running("", emptyList(), "", emptyMap(), emptyMap())
            fun show(s: State) { if (run == mine) mutable.value = s }
            try {
                val (opened, code) = connect(Connector(app))
                line = opened
                if (run != mine) { opened.close(); return@thread }
                val channel = SecureChannel.client(opened.input, opened.output, code)
                val s = SenderSession(channel, data)
                session = s
                var shown = 0L
                val result = s.run(
                    JSONObject().put("app", "android").put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim()).put("os", "Android ${Build.VERSION.RELEASE}"),
                    object : SenderSession.Listener {
                        override fun onConnected(newPhone: String, accepts: Set<String>) { last = last.copy(newPhone = newPhone); show(last) }
                        override fun onKind(kind: String) { last = last.copy(current = kind); show(last) }
                        override fun onProgress(kind: String, tally: Tally, sentBytes: Long) {
                            last = last.copy(done = last.done + (kind to tally), bytes = last.bytes + (kind to sentBytes))
                            val now = SystemClock.elapsedRealtime()
                            if (now - shown > 150) { shown = now; show(last) }
                        }
                    },
                ) { kinds.map { data.part(it) }.filter { it.count > 0 }.also { last = last.copy(parts = it); show(last) } }
                show(State.Done(result))
            } catch (e: WrongCodeException) {
                show(State.Failed(Problem.WRONG_CODE, emptyMap()))
            } catch (e: NotFoundException) {
                show(State.Failed(Problem.NOT_FOUND, emptyMap()))
            } catch (e: Exception) {
                android.util.Log.w("Transfer", "stopped", e)
                show(State.Failed(if (last.parts.isEmpty()) Problem.NOT_FOUND else Problem.DISCONNECTED, last.done))
            } finally {
                line?.close()
                line = null
                session = null
                data.clearTemporary()
                app.stopService(service)
            }
        }
    }
}
