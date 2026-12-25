package com.future.setup.receive

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.mtp.MtpDevice
import com.future.transfer.protocol.UsbPackets
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The cable between the two phones, with this phone in the computer's place.
 *
 * With the app on an old Android: accessory mode, an open line that carries everything.
 * Without it: the same file access a computer gets (MTP, and on an iPhone PTP, photos only).
 */
class UsbLink(private val context: Context, private val cancelled: () -> Boolean) : Closeable {
    enum class Step { CONNECT, OPEN_APP, ALLOW_FILES, APP_MISSING }

    private val usb = context.getSystemService(UsbManager::class.java)
    private var connection: UsbDeviceConnection? = null
    private var mtp: MtpDevice? = null
    private var gone = false
    var phoneName = ""
        private set

    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { gone = true }
    }

    init {
        context.registerReceiver(unplugged, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED))
        if (!context.packageManager.hasSystemFeature("android.hardware.usb.host")) throw Receiver.RouteException(Receiver.Problem.NO_CABLE)
    }

    private fun isAccessory(d: UsbDevice) = d.vendorId == 0x18D1 && d.productId in 0x2D00..0x2D05
    /** Hubs, keyboards, audio adapters and disks aren't phones. */
    private fun isPhone(d: UsbDevice) = d.deviceClass != UsbConstants.USB_CLASS_HUB &&
        (0 until d.interfaceCount).none { d.getInterface(it).interfaceClass in setOf(UsbConstants.USB_CLASS_HID, UsbConstants.USB_CLASS_AUDIO) } &&
        !((0 until d.interfaceCount).all { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE })

    private fun waitFor(seconds: Int, find: () -> UsbDevice?): UsbDevice? {
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (!cancelled() && System.nanoTime() < end) {
            find()?.let { return it }
            Thread.sleep(400)
        }
        return null
    }

    private fun phone() = usb.deviceList.values.firstOrNull(::isPhone)

    private fun open(device: UsbDevice): UsbDeviceConnection {
        if (!usb.hasPermission(device)) {
            // A system app may simply say yes. On a development phone Android asks.
            runCatching { UsbManager::class.java.getMethod("grantPermission", UsbDevice::class.java).invoke(usb, device) }
            if (!usb.hasPermission(device) && !ask(device)) throw Receiver.RouteException(Receiver.Problem.REFUSED)
        }
        return (usb.openDevice(device) ?: throw IOException("can't open the cable")).also { connection = it }
    }

    private fun ask(device: UsbDevice): Boolean {
        val answer = LinkedBlockingQueue<Boolean>()
        val action = context.packageName + ".USB"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { answer.offer(i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) }
        }
        context.registerReceiver(receiver, IntentFilter(action))
        try {
            // Mutable: Android puts the answer into it. Aimed at this app alone.
            usb.requestPermission(device, PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE))
            return answer.poll(60, TimeUnit.SECONDS) == true
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    // ---------- the app on the old phone ----------

    fun openApp(code: String, onStep: (Step) -> Unit): Pair<InputStream, OutputStream> {
        onStep(Step.CONNECT)
        while (!cancelled()) {
            val first = waitFor(3600) { phone() } ?: break
            phoneName = first.productName.orEmpty()
            val device = if (isAccessory(first)) first else {
                if (!introduce(first, code)) throw Receiver.RouteException(Receiver.Problem.NO_CABLE)
                onStep(Step.OPEN_APP)
                // The old phone leaves the bus and comes back as an accessory.
                waitFor(10) { usb.deviceList.values.firstOrNull(::isAccessory) }
            }
            if (device == null) { onStep(Step.APP_MISSING); Thread.sleep(1500); continue }
            gone = false
            return streams(device)
        }
        throw IOException("cancelled")
    }

    /** Android Open Accessory: tells the old phone who is here, so it opens the right app. False if it can't. */
    private fun introduce(device: UsbDevice, code: String): Boolean {
        val c = open(device)
        val version = ByteArray(2)
        if (c.controlTransfer(0xC0, 51, 0, 0, version, 2, 2000) != 2 || version[0].toInt() < 1) { c.close(); return false }
        val texts = listOf(UsbPackets.MANUFACTURER, UsbPackets.MODEL, "Future Transfer", "1", "https://github.com/yairzandberg10/FutureOS-", code)
        texts.forEachIndexed { i, t ->
            val b = t.toByteArray() + byteArrayOf(0)
            c.controlTransfer(0x40, 52, 0, i, b, b.size, 2000)
        }
        val ok = c.controlTransfer(0x40, 53, 0, 0, null, 0, 2000) >= 0
        c.close()
        return ok
    }

    private fun streams(device: UsbDevice): Pair<InputStream, OutputStream> {
        val c = open(device)
        val face = device.getInterface(0)
        if (!c.claimInterface(face, true)) throw IOException("the cable is in use")
        val (input, output) = endpoints(face)
        return UsbPackets.Input(Reader(c, input)::read) to UsbPackets.Output { b, n ->
            var sent = 0
            // The other phone may be busy for a while (a full buffer); a cut cable ends it at once.
            while (sent <= 0) {
                sent = c.bulkTransfer(output, b, n, 30_000)
                if (sent < 0 && (gone || cancelled())) throw IOException("cable out")
                if (sent < 0) throw IOException("the old phone stopped answering")
            }
        }
    }

    private fun endpoints(face: UsbInterface): Pair<UsbEndpoint, UsbEndpoint> {
        val all = (0 until face.endpointCount).map(face::getEndpoint).filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
        return all.first { it.direction == UsbConstants.USB_DIR_IN } to all.first { it.direction == UsbConstants.USB_DIR_OUT }
    }

    /**
     * A plain read with a time limit throws away what already arrived when the time runs out. A queued
     * request keeps waiting, so between looks at "was the cable pulled" nothing is lost.
     */
    private inner class Reader(private val c: UsbDeviceConnection, endpoint: UsbEndpoint) {
        private val request = UsbRequest().apply { if (!initialize(c, endpoint)) throw IOException("no line") }
        private val buffer = ByteBuffer.allocateDirect(UsbPackets.TRANSFER)
        private val quiet = 120_000L

        fun read(into: ByteArray): Int {
            buffer.clear()
            if (!request.queue(buffer)) return -1
            val start = System.nanoTime()
            while (true) {
                try {
                    val r = c.requestWait(1000) ?: return -1
                    if (r !== request) continue
                    buffer.flip()
                    val n = buffer.remaining()
                    buffer.get(into, 0, n)
                    // An empty answer after the cable is out isn't data.
                    return if (n == 0 && gone) -1 else n
                } catch (e: TimeoutException) {
                    if (gone || cancelled() || (System.nanoTime() - start) / 1_000_000 > quiet) { request.cancel(); return -1 }
                }
            }
        }
    }

    // ---------- without an app, like a computer ----------

    fun openFiles(onStep: (Step) -> Unit): MtpDevice {
        onStep(Step.CONNECT)
        while (!cancelled()) {
            val device = waitFor(3600) { phone() } ?: break
            gone = false
            onStep(Step.ALLOW_FILES)
            val c = open(device)
            val m = MtpDevice(device)
            if (m.open(c)) {
                mtp = m
                phoneName = listOfNotNull(m.deviceInfo?.manufacturer, m.deviceInfo?.model).joinToString(" ").ifEmpty { device.productName.orEmpty() }
                // No storage is listed until the person allows it on the old phone.
                while (!cancelled() && !gone) {
                    if (m.storageIds?.isNotEmpty() == true) return m
                    Thread.sleep(1000)
                }
                m.close()
                mtp = null
            } else {
                // Charging only: the choice on the old phone makes it leave the bus and come back.
                c.close()
            }
            connection = null
            Thread.sleep(1000)
        }
        throw IOException("cancelled")
    }

    override fun close() {
        gone = true
        runCatching { mtp?.close() }
        runCatching { connection?.close() }
        runCatching { context.unregisterReceiver(unplugged) }
    }
}
