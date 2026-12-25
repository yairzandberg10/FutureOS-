package com.future.messages.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64

/** ההשכמה בין הטלפונים (VAPID), והפורמט של SMS הבקרה. */
class ChatWakeTest {
    private val decoder = Base64.getUrlDecoder()

    @Test fun jwtIsSignedByTheKeyWeHandOut() = repeat(50) {
        val (private, public) = ChatWake.newKeys()
        val parts = ChatWake.jwt(ChatWake.Address("token", private, public), 1_000_000L).split('.')
        assertEquals(3, parts.size)
        assertTrue(String(decoder.decode(parts[1])).contains("\"aud\":\"https://fcm.googleapis.com\",\"exp\":1043200"))
        val raw = decoder.decode(public)
        assertEquals(65, raw.size)
        assertEquals(4, raw[0].toInt())
        val signature = decoder.decode(parts[2])
        assertEquals(64, signature.size)
        assertTrue(Signature.getInstance("SHA256withECDSAinP1363Format").run {
            initVerify(publicKey(raw)); update("${parts[0]}.${parts[1]}".toByteArray()); verify(signature)
        })
    }

    private fun publicKey(raw: ByteArray) = KeyFactory.getInstance("EC").generatePublic(
        ECPublicKeySpec(
            ECPoint(BigInteger(1, raw.copyOfRange(1, 33)), BigInteger(1, raw.copyOfRange(33, 65))),
            AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }.getParameterSpec(ECParameterSpec::class.java),
        )
    )

    private val uid = "a1B2".repeat(7)
    private val print = "0123456789abcdef".repeat(2)
    private val nonce = "0123456789abcdef"

    @Test fun controlSmsOfBothKindsOfPhones() {
        // Future Phone
        assertTrue(FutureChat.isControlSms("FOS1 V $nonce"))
        assertTrue(FutureChat.isControlSms("FOS1 H $uid $print $nonce"))
        assertTrue(FutureChat.isControlSms("FOS1 A $uid $print $nonce $nonce"))
        // אנדרואיד רגיל: המספר שלו וקוד האפליקציה בסוף
        assertTrue(FutureChat.isControlSms("FOS1 V $nonce FA+9qCX9VSu"))
        assertTrue(FutureChat.isControlSms("FOS1 H $uid $print $nonce +972501234567 FA+9qCX9VSu"))
        assertTrue(FutureChat.isControlSms("FOS1 A $uid $print $nonce $nonce FA+9qCX9VSu"))
    }

    @Test fun ordinaryMessagesAreNotSwallowed() {
        assertFalse(FutureChat.isControlSms("FOS1 זה קוד הקופון"))
        assertFalse(FutureChat.isControlSms("FOS1 V $nonce ועוד משהו"))
        assertFalse(FutureChat.isControlSms("FOS1 H $uid $print $nonce +972501234567"))
        assertFalse(FutureChat.isControlSms("שלום FOS1 V $nonce"))
    }

    /** SMS Retriever מוסר רק הודעה של עד 140 בתים, וכולה חייבת להיכנס ל-SMS אחד. */
    @Test fun controlSmsFitsInOneMessage() {
        assertTrue("FOS1 H $uid $print $nonce +972501234567 FA+9qCX9VSu".length <= 140)
        assertTrue("FOS1 A $uid $print $nonce $nonce FA+9qCX9VSu".length <= 140)
    }
}
