package com.future.settings.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    @Test fun newCodeHasTheShownShapeAndIsValid() {
        repeat(200) {
            val code = BackupCrypto.newCode()
            assertTrue(code, Regex("^[0-9A-Z]{4}(-[0-9A-Z]{4}){5}-[0-9A-Z]{2}$").matches(code))
            assertNotNull(BackupCrypto.keys(code))
        }
    }

    @Test fun codesDiffer() {
        assertNotEquals(BackupCrypto.newCode(), BackupCrypto.newCode())
    }

    @Test fun normalizeForgivesSpacesCaseAndLookAlikes() {
        val code = BackupCrypto.newCode()
        val messy = code.lowercase().replace("-", " ").replace('0', 'o').replace('1', 'l')
        assertEquals(BackupCrypto.normalize(code), BackupCrypto.normalize(messy))
    }

    @Test fun rejectsWrongLengthAndOverflow() {
        assertNull(BackupCrypto.normalize("ABCD"))
        assertNull(BackupCrypto.normalize("Z".repeat(26)))
        assertNull(BackupCrypto.keys("not a code"))
    }

    @Test fun keysAreStableAndSeparate() {
        val code = BackupCrypto.newCode()
        val a = BackupCrypto.keys(code)!!
        val b = BackupCrypto.keys(code.replace("-", ""))!!
        assertEquals(a.id, b.id)
        assertEquals(a.auth, b.auth)
        assertArrayEquals(a.key, b.key)
        assertEquals(32, a.id.length)
        assertEquals(43, a.auth.length)
        assertEquals(32, a.key.size)
    }

    @Test fun sealOpenRoundTrip() {
        val keys = BackupCrypto.keys(BackupCrypto.newCode())!!
        val plain = "{\"v\":1,\"contacts\":[\"שלום\"]}".toByteArray()
        val blob = BackupCrypto.seal(plain, keys)
        assertArrayEquals(byteArrayOf(0x46, 0x42, 0x4b, 0x31), blob.copyOfRange(0, 4))
        assertArrayEquals(plain, BackupCrypto.open(blob, keys))
    }

    @Test fun wrongCodeOrTamperingFails() {
        val keys = BackupCrypto.keys(BackupCrypto.newCode())!!
        val other = BackupCrypto.keys(BackupCrypto.newCode())!!
        val blob = BackupCrypto.seal("secret".toByteArray(), keys)
        assertNull(BackupCrypto.open(blob, other))
        val tampered = blob.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNull(BackupCrypto.open(tampered, keys))
        assertNull(BackupCrypto.open(byteArrayOf(1, 2, 3), keys))
    }

    @Test fun serverOnlySeesCiphertext() {
        val keys = BackupCrypto.keys(BackupCrypto.newCode())!!
        val blob = BackupCrypto.seal("0501234567 secret number".toByteArray(), keys)
        assertTrue(!String(blob, Charsets.ISO_8859_1).contains("0501234567"))
    }
}
