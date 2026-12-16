package com.future.settings.update

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyExtraTest {

    @Test
    fun `failure labels map every known code`() {
        assertEquals("הקובץ שהורד פגום. נסה שוב", UpdatePolicy.failureLabel("hash"))
        assertEquals("הקובץ שהורד פגום. נסה שוב", UpdatePolicy.failureLabel("size"))
        assertEquals("העדכון לא חתום במפתח של FutureOS ולא הותקן", UpdatePolicy.failureLabel("signature"))
        assertEquals("העדכון לא מתאים לאפליקציה המותקנת", UpdatePolicy.failureLabel("version"))
        assertEquals("אין חיבור לשרת. נסה שוב מאוחר יותר", UpdatePolicy.failureLabel("network"))
        assertEquals("ההתקנה נכשלה", UpdatePolicy.failureLabel("install_failed_7"))
        assertEquals("העדכון נכשל", UpdatePolicy.failureLabel("something-new"))
    }

    @Test
    fun `manifest whose expiry is not after its issue time is rejected`() {
        val now = 1_000_000_000L
        assertFalse(UpdatePolicy.manifestValid("a", "a", now, now, now))
        assertFalse(UpdatePolicy.distManifestValid("*", now, now - 1, now))
    }

    @Test
    fun `expiry inside the clock skew window is still accepted, beyond it is not`() {
        val now = 1_000_000_000L
        val issued = now - 3_600_000L
        assertTrue(UpdatePolicy.manifestValid("a", "a", issued, now - UpdatePolicy.CLOCK_SKEW_MS, now))
        assertFalse(UpdatePolicy.manifestValid("a", "a", issued, now - UpdatePolicy.CLOCK_SKEW_MS - 1, now))
    }

    @Test
    fun `p1363 to der adds a zero byte when the high bit is set`() {
        val raw = ByteArray(64)
        raw[0] = 0x80.toByte()
        raw[63] = 1
        val der = UpdatePolicy.p1363ToDer(raw)
        // SEQUENCE(38) { INTEGER(33) 00 80 00.. , INTEGER(1) 01 }
        assertEquals(0x30, der[0].toInt())
        assertEquals(38, der[1].toInt())
        assertEquals(0x02, der[2].toInt())
        assertEquals(33, der[3].toInt())
        assertEquals(0, der[4].toInt())
        assertEquals(0x80, der[5].toInt() and 0xff)
        assertArrayEquals(byteArrayOf(0x02, 0x01, 0x01), der.copyOfRange(der.size - 3, der.size))
        assertEquals(40, der.size)
    }

    @Test
    fun `p1363 to der strips leading zeros but keeps a single zero integer`() {
        val raw = ByteArray(64) // r = 0, s = 0
        val der = UpdatePolicy.p1363ToDer(raw)
        assertArrayEquals(byteArrayOf(0x30, 0x06, 0x02, 0x01, 0x00, 0x02, 0x01, 0x00), der)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `p1363 rejects odd length signatures`() {
        UpdatePolicy.p1363ToDer(ByteArray(63))
    }

    @Test
    fun `transport allows only https outside debug`() {
        assertFalse(UpdatePolicy.transportAllowed("ftp://x", debug = true))
        assertFalse(UpdatePolicy.transportAllowed("HTTPS://x", debug = false))
    }
}
