package com.future.transfer.protocol

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom

/**
 * The secret shown on the new phone. 16 characters out of 32 = 80 random bits, so it can't be
 * guessed even by someone who recorded the whole connection. No 0/O/1/I: it is read off one
 * screen and typed on another.
 */
object PairingCode {
    const val LENGTH = 16
    private const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    fun generate(random: SecureRandom = SecureRandom()): String =
        buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    /** Upper case without spaces or dashes, or null when it can't be a code. */
    fun normalize(input: String): String? {
        val clean = input.uppercase().filter { !it.isWhitespace() && it != '-' }
        return clean.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }

    fun display(code: String): String = code.chunked(4).joinToString(" ")
}

/** What the QR on the new phone holds: where to connect, the code, and the phone's own hotspot if it opened one. */
data class PairingLink(
    val hosts: List<String>,
    val port: Int,
    val code: String,
    val ssid: String? = null,
    val password: String? = null,
) {
    fun encode(): String {
        fun e(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return buildString {
            append("$SCHEME://transfer?v=1&h=").append(e(hosts.joinToString(",")))
            append("&p=").append(port).append("&c=").append(code)
            if (ssid != null) append("&s=").append(e(ssid))
            if (password != null) append("&w=").append(e(password))
        }
    }

    companion object {
        const val SCHEME = "futurephone"
        const val DEFAULT_PORT = 47800
        private val HOST = Regex("[0-9A-Za-z.:-]{1,64}")

        fun parse(text: String): PairingLink? {
            val prefix = "$SCHEME://transfer?"
            if (!text.trim().startsWith(prefix, ignoreCase = true)) return null
            val q = text.trim().substring(prefix.length).split('&').mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else it.substring(0, i) to runCatching { URLDecoder.decode(it.substring(i + 1), "UTF-8") }.getOrDefault("")
            }.toMap()
            if (q["v"] != "1") return null
            val code = PairingCode.normalize(q["c"].orEmpty()) ?: return null
            val port = q["p"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val hosts = q["h"].orEmpty().split(',').filter { HOST.matches(it) }
            if (hosts.isEmpty()) return null
            return PairingLink(hosts, port, code, q["s"]?.takeIf { it.isNotEmpty() }, q["w"]?.takeIf { it.isNotEmpty() })
        }
    }
}
