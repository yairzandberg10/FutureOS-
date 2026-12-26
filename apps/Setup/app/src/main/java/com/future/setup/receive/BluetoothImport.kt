package com.future.setup.receive

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.future.setup.SetupState
import com.future.sharednav.root.RootShell
import com.future.transfer.protocol.Kinds
import com.future.transfer.protocol.MessageBox
import com.future.transfer.protocol.PhoneBook
import com.future.transfer.protocol.Tally
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.util.UUID

/**
 * Contacts, calls and messages the way a car reads them, from a phone that has no app for this: an
 * iPhone, a Nokia, a Navi. The old phone asks its owner whether to allow it.
 */
@SuppressLint("MissingPermission")
class BluetoothImport(
    private val context: Context,
    private val device: BluetoothDevice,
    private val sink: PhoneSink,
    private val progress: Receiver.Progress,
    private val hold: (Closeable) -> Unit,
) {
    fun run() {
        adapter(context)?.cancelDiscovery()
        pair()
        // The two are separate doors: a phone may open its contacts and not its messages.
        val book = connect(PhoneBook.SERVICE_UUID)?.use { s ->
            runCatching { PhoneBook.pull(s.inputStream, s.outputStream) { progress.report(it, Tally(), 0) } }.getOrNull()
        }
        book?.let {
            save(Kinds.CONTACTS, it.contacts)
            save(Kinds.CALLS, it.calls)
        }
        val messages = connect(MessageBox.SERVICE_UUID)?.use { s ->
            runCatching { MessageBox.pull(s.inputStream, s.outputStream) }.getOrNull()
        }
        messages?.let { save(Kinds.SMS, it) }
        if (book == null && messages == null) throw Receiver.RouteException(Receiver.Problem.REFUSED)
    }

    private fun save(kind: String, items: List<JSONObject>) {
        var tally = Tally()
        items.chunked(100).forEach {
            tally += sink.addItems(kind, JSONArray(it))
            progress.report(kind, tally, 0)
        }
    }

    private fun pair() {
        if (device.bondState == BluetoothDevice.BOND_BONDED) return
        if (device.bondState == BluetoothDevice.BOND_NONE) device.createBond()
        // The number shows on both phones and both have to say yes.
        val end = System.nanoTime() + 60_000_000_000L
        var began = false
        while (System.nanoTime() < end) {
            when (device.bondState) {
                BluetoothDevice.BOND_BONDED -> return
                BluetoothDevice.BOND_BONDING -> began = true
                else -> if (began) break
            }
            Thread.sleep(400)
        }
        throw Receiver.RouteException(Receiver.Problem.REFUSED)
    }

    private fun connect(service: String): BluetoothSocket? {
        // The first try often only makes the old phone ask "allow?", so it's given time to be answered.
        repeat(4) { attempt ->
            val socket = device.createRfcommSocketToServiceRecord(UUID.fromString(service))
            hold(socket)
            try {
                socket.connect()
                return socket
            } catch (e: IOException) {
                runCatching { socket.close() }
                if (attempt < 3) Thread.sleep(4000)
            }
        }
        return null
    }

    companion object {
        fun adapter(context: Context): BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

        fun turnOn(context: Context): Boolean {
            val a = adapter(context) ?: return false
            if (!a.isEnabled) RootShell.run("svc bluetooth enable")
            for (i in 0 until 30) { if (a.isEnabled) break; Thread.sleep(300) }
            if (!a.isEnabled) return false
            // The name that the instructions tell people to look for on the old phone. A phone in use has a name already.
            if (SetupState.guest(context)) return true
            val owner = SetupState.name(context)
            runCatching { a.name = if (owner.isBlank()) "Future Phone" else "Future Phone - $owner" }
            return true
        }

        private fun isPhone(d: BluetoothDevice): Boolean = when (d.bluetoothClass?.majorDeviceClass) {
            android.bluetooth.BluetoothClass.Device.Major.PHONE -> true
            // Some phones don't say what they are; headphones, watches and computers do.
            null, android.bluetooth.BluetoothClass.Device.Major.UNCATEGORIZED, android.bluetooth.BluetoothClass.Device.Major.MISC -> true
            else -> false
        }

        /** Phones already paired, and then every phone nearby that shows itself. Close to stop looking. */
        fun search(context: Context, onFound: (BluetoothDevice, String) -> Unit): Closeable {
            val a = adapter(context) ?: return Closeable { }
            fun offer(d: BluetoothDevice, name: String?) { if (isPhone(d) && !name.isNullOrBlank()) onFound(d, name) }
            a.bondedDevices.orEmpty().forEach { offer(it, it.name) }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (i.action == BluetoothAdapter.ACTION_DISCOVERY_FINISHED) { a.startDiscovery(); return }
                    @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    offer(d, i.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: d.name)
                }
            }
            context.registerReceiver(receiver, IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_NAME_CHANGED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            })
            a.startDiscovery()
            return Closeable {
                runCatching { context.unregisterReceiver(receiver) }
                runCatching { a.cancelDiscovery() }
            }
        }
    }
}
