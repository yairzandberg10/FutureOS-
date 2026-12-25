package com.future.transfer.protocol

import org.json.JSONObject
import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The other side doesn't have the code that is on the screen (or someone is in the middle). */
class WrongCodeException : IOException("wrong pairing code")

class ProtocolException(message: String) : IOException(message)

/**
 * The encrypted line between the two phones, over any pair of streams (Wi-Fi socket or USB).
 *
 * Handshake: each side sends a one-time P-256 key and a nonce, and proves it knows the pairing
 * code with an HMAC over everything both sides sent. The keys come from HKDF(ECDH + code), so
 * without the code nobody can join or stand in the middle, and a recording can't be opened later.
 *
 *   client: "FPT1" 01 nonce[16] pub[65]
 *   server: "FPT1" 01 nonce[16] pub[65] tag[32]
 *   client: tag[32]
 *
 * After it, records: length[4] ciphertext. AES-256-GCM, nonce = record counter, length is
 * authenticated too. The first plaintext byte is the frame type.
 */
class SecureChannel private constructor(
    private val input: DataInputStream,
    private val output: OutputStream,
    sendKey: ByteArray,
    receiveKey: ByteArray,
) : Closeable {
    private val sendKey = SecretKeySpec(sendKey, "AES")
    private val receiveKey = SecretKeySpec(receiveKey, "AES")
    private val encrypt = Cipher.getInstance("AES/GCM/NoPadding")
    private val decrypt = Cipher.getInstance("AES/GCM/NoPadding")
    private var sent = 0L
    private var received = 0L

    class Frame(val type: Int, private val data: ByteArray) {
        val size: Int get() = data.size - 1
        fun json(): JSONObject {
            if (type != JSON) throw ProtocolException("expected a message, got file data")
            return JSONObject(String(data, 1, size, Charsets.UTF_8))
        }
        fun writeTo(out: OutputStream) = out.write(data, 1, size)
        fun update(digest: MessageDigest) = digest.update(data, 1, size)
    }

    @Synchronized
    fun send(type: Int, data: ByteArray, offset: Int = 0, length: Int = data.size) {
        val total = 1 + length + TAG
        if (total > MAX_RECORD) throw ProtocolException("record too large")
        val head = ByteBuffer.allocate(4).putInt(total).array()
        encrypt.init(Cipher.ENCRYPT_MODE, sendKey, GCMParameterSpec(TAG * 8, nonce(sent++)))
        encrypt.updateAAD(head)
        val record = ByteArray(4 + total)
        System.arraycopy(head, 0, record, 0, 4)
        var n = 4
        n += encrypt.update(byteArrayOf(type.toByte()), 0, 1, record, n)
        n += encrypt.doFinal(data, offset, length, record, n)
        output.write(record, 0, n)
        output.flush()
    }

    fun sendJson(message: JSONObject) = send(JSON, message.toString().toByteArray(Charsets.UTF_8))

    fun receive(): Frame {
        while (true) {
            val head = ByteArray(4)
            input.readFully(head)
            val total = ByteBuffer.wrap(head).int
            if (total < 1 + TAG || total > MAX_RECORD) throw ProtocolException("bad record length")
            val sealed = ByteArray(total)
            input.readFully(sealed)
            decrypt.init(Cipher.DECRYPT_MODE, receiveKey, GCMParameterSpec(TAG * 8, nonce(received++)))
            decrypt.updateAAD(head)
            val plain = decrypt.doFinal(sealed)
            val type = plain[0].toInt()
            if (type != PING) return Frame(type, plain)
        }
    }

    /** Keeps the line open while a phone is busy (an iPhone fetching a photo from iCloud, for example). */
    fun ping() = send(PING, ByteArray(0))

    fun expect(vararg types: String): JSONObject {
        val m = receive().json()
        val t = m.optString("t")
        if (t !in types) throw ProtocolException("expected ${types.joinToString("/")}, got $t")
        return m
    }

    private fun nonce(counter: Long): ByteArray = ByteBuffer.allocate(12).putInt(0).putLong(counter).array()

    override fun close() {
        runCatching { output.close() }
        runCatching { input.close() }
    }

    companion object {
        const val JSON = 1
        const val DATA = 2
        const val PING = 3
        /** 4 MB: room for one picture message inside a JSON record; files go in pieces of [FILE_CHUNK]. */
        const val MAX_RECORD = 4 * 1024 * 1024
        const val FILE_CHUNK = 256 * 1024
        private const val TAG = 16
        private val MAGIC = "FPT1".toByteArray(Charsets.US_ASCII) + byteArrayOf(1)
        private val INFO = "future-transfer v1".toByteArray(Charsets.US_ASCII)
        private const val HELLO = 5 + 16 + 65

        /** The old phone, which connects. */
        fun client(input: InputStream, output: OutputStream, code: String): SecureChannel {
            val din = DataInputStream(input)
            val mine = Crypto.newKeyPair()
            val hello = hello(mine.public as ECPublicKey)
            output.write(hello)
            output.flush()
            val theirHello = readHello(din)
            val serverTag = ByteArray(32).also { din.readFully(it) }
            val k = keys(mine, theirHello, hello, theirHello, code)
            if (!MessageDigest.isEqual(serverTag, k.serverTag)) throw WrongCodeException()
            output.write(k.clientTag)
            output.flush()
            return SecureChannel(din, output, k.clientToServer, k.serverToClient)
        }

        /** The new phone, which shows the code. */
        fun server(input: InputStream, output: OutputStream, code: String): SecureChannel {
            val din = DataInputStream(input)
            val theirHello = readHello(din)
            val mine = Crypto.newKeyPair()
            val hello = hello(mine.public as ECPublicKey)
            val k = keys(mine, theirHello, theirHello, hello, code)
            output.write(hello + k.serverTag)
            output.flush()
            val clientTag = ByteArray(32)
            // An old phone with the wrong code hangs up here instead of answering.
            try { din.readFully(clientTag) } catch (e: EOFException) { throw WrongCodeException() }
            if (!MessageDigest.isEqual(clientTag, k.clientTag)) throw WrongCodeException()
            return SecureChannel(din, output, k.serverToClient, k.clientToServer)
        }

        private class Keys(val clientToServer: ByteArray, val serverToClient: ByteArray, val serverTag: ByteArray, val clientTag: ByteArray)

        private fun hello(pub: ECPublicKey): ByteArray =
            MAGIC + ByteArray(16).also { SecureRandom().nextBytes(it) } + Crypto.encodePublic(pub)

        private fun readHello(din: DataInputStream): ByteArray {
            val h = ByteArray(HELLO)
            din.readFully(h)
            if (!h.copyOf(MAGIC.size).contentEquals(MAGIC)) throw ProtocolException("not a Future Transfer connection")
            return h
        }

        private fun keys(mine: java.security.KeyPair, theirs: ByteArray, clientHello: ByteArray, serverHello: ByteArray, code: String): Keys {
            val params = (mine.public as ECPublicKey).params
            val shared = try {
                Crypto.ecdh(mine, Crypto.decodePublic(theirs.copyOfRange(21, HELLO), params))
            } catch (e: Exception) {
                throw ProtocolException("bad key from the other phone")
            }
            return derive(shared, code, Crypto.sha256(clientHello, serverHello))
        }

        /** Split out so the iPhone app can be checked against the same numbers (ProtocolVectorsTest). */
        private fun derive(shared: ByteArray, code: String, transcript: ByteArray): Keys {
            val okm = Crypto.hkdf(transcript, shared + code.toByteArray(Charsets.US_ASCII), INFO, 128)
            fun part(i: Int) = okm.copyOfRange(i * 32, (i + 1) * 32)
            return Keys(
                part(0), part(1),
                Crypto.hmac(part(2), "server".toByteArray(), transcript),
                Crypto.hmac(part(3), "client".toByteArray(), transcript),
            )
        }

        internal fun deriveForTest(shared: ByteArray, code: String, transcript: ByteArray): List<ByteArray> =
            derive(shared, code, transcript).let { listOf(it.clientToServer, it.serverToClient, it.serverTag, it.clientTag) }
    }
}
