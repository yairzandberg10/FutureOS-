package com.future.transfer.protocol

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Streams over USB transfers (Android Open Accessory). A USB transfer only ends on a packet that
 * isn't full, so one of exactly 512 bytes would wait forever on the other side. Every transfer
 * therefore starts with its length and gets one spare byte when it would come out even.
 */
object UsbPackets {
    /** What an Android phone reads at once in accessory mode. */
    const val TRANSFER = 16_384
    private const val PACKET = 512
    private const val HEAD = 2
    private const val PAYLOAD = TRANSFER - HEAD - 1

    class Output(private val send: (ByteArray, Int) -> Unit) : OutputStream() {
        private val buf = ByteArray(TRANSFER)
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        @Synchronized
        override fun write(b: ByteArray, off: Int, len: Int) {
            var p = off
            while (p < off + len) {
                val n = minOf(PAYLOAD, off + len - p)
                buf[0] = (n shr 8).toByte()
                buf[1] = n.toByte()
                System.arraycopy(b, p, buf, HEAD, n)
                val total = HEAD + n
                send(buf, if (total % PACKET == 0) total + 1 else total)
                p += n
            }
        }
    }

    /** [receive] fills the buffer with one transfer and returns its size, or -1 when the cable is out. */
    class Input(private val receive: (ByteArray) -> Int) : InputStream() {
        private val buf = ByteArray(TRANSFER)
        private var pos = 0
        private var end = 0

        private fun fill(): Boolean {
            while (true) {
                val n = receive(buf)
                if (n < 0) return false
                if (n < HEAD) continue
                val len = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
                if (len + HEAD > n) throw EOFException("USB transfer was cut")
                if (len == 0) continue
                pos = HEAD
                end = HEAD + len
                return true
            }
        }

        override fun read(): Int = if (pos < end || fill()) buf[pos++].toInt() and 0xFF else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= end && !fill()) return -1
            val n = minOf(len, end - pos)
            System.arraycopy(buf, pos, b, off, n)
            pos += n
            return n
        }
    }

    /** How the new phone introduces itself to the old one; the companion app opens by these. */
    const val MANUFACTURER = "Future System"
    const val MODEL = "Future Phone"
}
