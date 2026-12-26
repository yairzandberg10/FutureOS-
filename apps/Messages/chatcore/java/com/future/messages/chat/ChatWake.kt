package com.future.messages.chat

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * השכמה של טלפון אנדרואיד רגיל שהאפליקציה בו סגורה, בלי שרת ובלי תשלום.
 *
 * Push רגיל של Firebase דורש שרת שמחזיק מפתח סודי. Web Push (RFC 8030 + VAPID, RFC 8292)
 * לא: כל טלפון יוצר זוג מפתחות משלו, נרשם איתם בשירותי Google Play ומקבל כתובת. את הכתובת
 * והמפתח הוא מוסר רק לאנשי קשר שאומתו, בהודעת צ'אט מוצפנת, והשולח מבקש בעצמו מ-Google
 * להעיר אותו. בבקשה אין תוכן ואין מספרים: רק "יש משהו בתור". את ההודעה עצמה הטלפון מושך
 * ומפענח כרגיל. זה אותו מנגנון של UnifiedPush embedded FCM distributor.
 *
 * מה איש קשר יכול לעשות עם הכתובת: להעיר את הטלפון. כתוב לתור הוא יכול ממילא.
 */
internal object ChatWake {
    private const val TAG = "ChatWake"
    private const val ORIGIN = "https://fcm.googleapis.com"
    private const val JWT_LIFETIME_S = 12 * 60 * 60L
    /** ימים שההשכמה מחכה לטלפון כבוי. ההודעה עצמה מחכה בתור 30 יום. */
    private const val TTL_S = 7 * 24 * 60 * 60
    private val TOKEN = Regex("[A-Za-z0-9_:-]{20,400}")
    private val B64URL = Regex("[A-Za-z0-9_-]{40,400}")
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    enum class Result { SENT, GONE, FAILED }

    /** [token] - הכתובת אצל Google. המפתחות ב-base64url: PKCS#8, ונקודה לא דחוסה (65 בתים). */
    class Address(val token: String, val privateKey: String, val publicKey: String) {
        fun toJson(): JSONObject = JSONObject().put("e", token).put("k", privateKey).put("u", publicKey)

        companion object {
            /** מגיע מאיש קשר: רק תווים בטוחים. שרת היעד קבוע אצלנו ולא נלקח מההודעה. */
            fun parse(json: JSONObject): Address? {
                val address = Address(json.optString("e"), json.optString("k"), json.optString("u"))
                return address.takeIf { TOKEN.matches(it.token) && B64URL.matches(it.privateKey) && B64URL.matches(it.publicKey) }
            }
        }
    }

    /** זוג מפתחות חדש: (פרטי, ציבורי). */
    fun newKeys(): Pair<String, String> {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val point = (pair.public as ECPublicKey).w
        val raw = byteArrayOf(4) + fixed32(point.affineX.toByteArray()) + fixed32(point.affineY.toByteArray())
        return encoder.encodeToString(pair.private.encoded) to encoder.encodeToString(raw)
    }

    /** חוסם - לקרוא מ-thread רקע. */
    fun send(address: Address): Result {
        val first = post("$ORIGIN/fcm/send/${address.token}", address)
        return if (first == Result.SENT) first else post("$ORIGIN/wp/${address.token}", address)
    }

    private fun post(url: String, address: Address): Result {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Authorization", "vapid t=${jwt(address, System.currentTimeMillis() / 1000)}, k=${address.publicKey}")
            connection.setRequestProperty("TTL", TTL_S.toString())
            connection.setRequestProperty("Urgency", "high")
            // כמה הודעות ברצף לטלפון כבוי = השכמה אחת
            connection.setRequestProperty("Topic", "inbox")
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(0)
            connection.outputStream.close()
            val code = connection.responseCode
            if (code in 200..299) {
                Log.i(TAG, "Wake sent")
                return Result.SENT
            }
            Log.w(TAG, "Wake refused: $code ${connection.errorStream?.bufferedReader()?.use { it.readText() }?.replace(address.token, "…")?.take(300)}")
            if (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_GONE) Result.GONE else Result.FAILED
        } finally {
            connection.disconnect()
        }
    }

    /** JWT של VAPID, חתום ב-ES256. */
    fun jwt(address: Address, nowSeconds: Long): String {
        val head = encoder.encodeToString("""{"typ":"JWT","alg":"ES256"}""".toByteArray())
        val body = encoder.encodeToString(
            """{"aud":"$ORIGIN","exp":${nowSeconds + JWT_LIFETIME_S},"sub":"mailto:push@futureos.invalid"}""".toByteArray()
        )
        val key: PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getUrlDecoder().decode(address.privateKey)))
        val der = Signature.getInstance("SHA256withECDSA").run { initSign(key); update("$head.$body".toByteArray()); sign() }
        return "$head.$body.${encoder.encodeToString(rawSignature(der))}"
    }

    /** SEQUENCE { INTEGER r, INTEGER s } -> r||s, 32 בתים כל אחד. */
    private fun rawSignature(der: ByteArray): ByteArray {
        // P-256: האורך תמיד קטן מ-128, אז שדה האורך הוא בית אחד
        val rLength = der[3].toInt()
        val r = der.copyOfRange(4, 4 + rLength)
        val sLength = der[5 + rLength].toInt()
        val s = der.copyOfRange(6 + rLength, 6 + rLength + sLength)
        return fixed32(r) + fixed32(s)
    }

    private fun fixed32(number: ByteArray): ByteArray =
        if (number.size >= 32) number.copyOfRange(number.size - 32, number.size) else ByteArray(32 - number.size) + number
}
