package com.future.settings.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * ההצפנה של גיבוי Future+. רצה רק בטלפון; השרת מקבל בייטים מוצפנים ולא יכול לפענח.
 *
 * קוד השחזור: 128 ביט אקראיים, 26 תווים ב-Crockford base32 (בלי I, L, O, U), מוצג בקבוצות של 4.
 * מהקוד נגזרים ב-HKDF-SHA256 שלושה ערכים נפרדים:
 *  - id: הכתובת של הגיבוי בשרת (גם טלפון חדש מגיע אליה עם אותו קוד)
 *  - auth: סוד שהשרת שומר רק את ה-SHA-256 שלו, כדי שרק בעל הקוד יקרא, יעלה או ימחק
 *  - key: מפתח AES-256, שלא יוצא מהטלפון אף פעם
 * הקוד אקראי לגמרי (לא סיסמה), ולכן HKDF מספיק ואין צורך ב-KDF איטי.
 *
 * הקובץ: "FBK1" | nonce (12) | AES-256-GCM(gzip(json)), כשה-id הוא ה-AAD.
 */
object BackupCrypto {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val CODE_CHARS = 26
    private val MAGIC = byteArrayOf(0x46, 0x42, 0x4b, 0x31)
    private const val NONCE = 12
    private const val TAG_BITS = 128
    private val SALT = "FutureOS backup v1".toByteArray(Charsets.US_ASCII)
    /** תקרה לפענוח, כדי שקובץ פגום לא ינפח את הזיכרון. */
    const val MAX_PLAIN_BYTES = 64 * 1024 * 1024

    class Keys(val id: String, val auth: String, val key: ByteArray)

    private val random = SecureRandom()

    fun newCode(): String {
        val bytes = ByteArray(16).also { random.nextBytes(it) }
        return format(encode(bytes))
    }

    /** "ABCD-EFGH-..." לתצוגה. */
    fun format(code: String): String = code.chunked(4).joinToString("-")

    /** מנקה רווחים ומקפים ומתקן בלבול נפוץ (O/0, I/L/1). null = לא קוד תקין. */
    fun normalize(input: String): String? {
        val s = input.uppercase()
            .filter { it.isLetterOrDigit() }
            .map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }
            .joinToString("")
        if (s.length != CODE_CHARS || s.any { it !in ALPHABET }) return null
        // 26 תווים = 130 ביט; שני הביטים העליונים חייבים להיות 0, אז התו הראשון הוא 0-7
        if (ALPHABET.indexOf(s[0]) > 7) return null
        return s
    }

    fun keys(code: String): Keys? {
        val clean = normalize(code) ?: return null
        val ikm = decode(clean)
        val prk = hmac(SALT, ikm)
        val id = expand(prk, "id", 16).joinToString("") { "%02x".format(it) }
        val auth = Base64.getUrlEncoder().withoutPadding().encodeToString(expand(prk, "auth", 32))
        return Keys(id, auth, expand(prk, "enc", 32))
    }

    fun seal(plain: ByteArray, keys: Keys): ByteArray {
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(plain) } }.toByteArray()
        val nonce = ByteArray(NONCE).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keys.key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad(keys))
        return MAGIC + nonce + cipher.doFinal(zipped)
    }

    /** null = קוד שגוי, קובץ פגום או קובץ של קוד אחר. */
    fun open(blob: ByteArray, keys: Keys): ByteArray? = try {
        if (blob.size < MAGIC.size + NONCE + TAG_BITS / 8 || !blob.copyOfRange(0, 4).contentEquals(MAGIC)) null
        else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keys.key, "AES"),
                GCMParameterSpec(TAG_BITS, blob, MAGIC.size, NONCE),
            )
            cipher.updateAAD(aad(keys))
            val zipped = cipher.doFinal(blob, MAGIC.size + NONCE, blob.size - MAGIC.size - NONCE)
            gunzip(zipped)
        }
    } catch (e: Exception) {
        null
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun aad(keys: Keys) = MAGIC + keys.id.toByteArray(Charsets.US_ASCII)

    private fun gunzip(bytes: ByteArray): ByteArray? {
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_PLAIN_BYTES) return null
            }
        }
        return out.toByteArray()
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    /** HKDF-Expand (RFC 5869) לאורך של עד 32 בייט. */
    private fun expand(prk: ByteArray, info: String, length: Int): ByteArray {
        require(length <= 32)
        return hmac(prk, info.toByteArray(Charsets.US_ASCII) + byteArrayOf(1)).copyOf(length)
    }

    private fun encode(bytes: ByteArray): String {
        // 128 ביט -> 26 תווים של 5 ביט, משמאל לימין, עם שני ביטים של אפס בהתחלה
        val bits = java.math.BigInteger(1, bytes)
        val sb = StringBuilder()
        for (i in CODE_CHARS - 1 downTo 0) sb.append(ALPHABET[bits.shiftRight(i * 5).toInt() and 31])
        return sb.toString()
    }

    private fun decode(code: String): ByteArray {
        var bits = java.math.BigInteger.ZERO
        for (c in code) bits = bits.shiftLeft(5).or(java.math.BigInteger.valueOf(ALPHABET.indexOf(c).toLong()))
        val raw = bits.toByteArray()
        // BigInteger יכול להחזיר בייט סימן נוסף או פחות בייטים; מיישרים ל-16
        return ByteArray(16).also { out ->
            val src = if (raw.size > 16) raw.copyOfRange(raw.size - 16, raw.size) else raw
            System.arraycopy(src, 0, out, 16 - src.size, src.size)
        }
    }
}
