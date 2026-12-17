package com.future.settings.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** חתימת ה-manifest וכלל ה-issued_at המונוטוני (תיקון U5 בסקירת האבטחה). */
class UpdateManifestRulesTest {

    private val key: KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val pub = Base64.getEncoder().encodeToString(key.public.encoded)

    private fun sign(text: String, p1363: Boolean): String {
        val alg = if (p1363) "SHA256withECDSAinP1363Format" else "SHA256withECDSA"
        val sig = Signature.getInstance(alg).run {
            initSign(key.private)
            update(text.toByteArray(Charsets.UTF_8))
            sign()
        }
        return Base64.getEncoder().encodeToString(sig)
    }

    private fun manifest(issuedAt: Long) =
        "{\"v\":1,\"device_id\":\"*\",\"issued_at\":$issuedAt,\"expires_at\":${issuedAt + 1000},\"updates\":[]}"

    // ---------- חתימה ----------

    @Test
    fun acceptsWebCryptoAndDerSignatures() {
        val m = manifest(5)
        assertTrue(UpdatePolicy.verifySignature(m, sign(m, p1363 = true), pub))
        assertTrue(UpdatePolicy.verifySignature(m, sign(m, p1363 = false), pub))
    }

    @Test
    fun aSignatureCoversTheIssueTime() {
        // מי שמנסה "לרענן" manifest ישן על ידי שינוי issued_at שובר את החתימה
        val old = manifest(5)
        val sig = sign(old, p1363 = true)
        assertFalse(UpdatePolicy.verifySignature(manifest(6), sig, pub))
    }

    @Test
    fun rejectsAFlippedByteAnEmptySignatureAndATruncatedOne() {
        val m = manifest(5)
        val raw = Base64.getDecoder().decode(sign(m, p1363 = true))
        val flipped = raw.copyOf().also { it[10] = (it[10].toInt() xor 0x01).toByte() }
        assertFalse(UpdatePolicy.verifySignature(m, Base64.getEncoder().encodeToString(flipped), pub))
        assertFalse(UpdatePolicy.verifySignature(m, "", pub))
        assertFalse(UpdatePolicy.verifySignature(m, Base64.getEncoder().encodeToString(raw.copyOf(63)), pub))
    }

    @Test
    fun rejectsAnotherKeyAndAGarbageKey() {
        val m = manifest(5)
        val sig = sign(m, p1363 = true)
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertFalse(UpdatePolicy.verifySignature(m, sig, Base64.getEncoder().encodeToString(other.public.encoded)))
        assertFalse(UpdatePolicy.verifySignature(m, sig, "AAAA"))
    }

    // ---------- issued_at מונוטוני ----------

    @Test
    fun firstManifestIsAlwaysAccepted() {
        assertTrue(UpdatePolicy.notRolledBack(issuedAt = 1L, lastAcceptedIssuedAt = 0L))
    }

    @Test
    fun theSameManifestServedAgainIsAccepted() {
        assertTrue(UpdatePolicy.notRolledBack(issuedAt = 1_000L, lastAcceptedIssuedAt = 1_000L))
    }

    @Test
    fun aNewerManifestIsAcceptedAndAnOlderOneIsRejected() {
        assertTrue(UpdatePolicy.notRolledBack(issuedAt = 2_000L, lastAcceptedIssuedAt = 1_000L))
        assertFalse(UpdatePolicy.notRolledBack(issuedAt = 999L, lastAcceptedIssuedAt = 1_000L))
    }

    @Test
    fun theStoredIssueTimeNeverGoesDown() {
        assertEquals(2_000L, UpdatePolicy.nextAcceptedIssuedAt(2_000L, 1_000L))
        assertEquals(2_000L, UpdatePolicy.nextAcceptedIssuedAt(1_000L, 2_000L))
        assertEquals(5L, UpdatePolicy.nextAcceptedIssuedAt(5L, 0L))
    }

    @Test
    fun aValidButOlderSignedManifestIsStillRejectedAsARollback() {
        // שני manifests חתומים ובתוקף; אחרי שהחדש התקבל, הישן (replay) נדחה
        val now = 1_700_000_000_000L
        val older = now - 60_000L
        val newer = now - 1_000L
        val hour = 3_600_000L
        assertTrue(UpdatePolicy.distManifestValid(UpdatePolicy.ANY_DEVICE, older, older + hour, now))
        assertTrue(UpdatePolicy.distManifestValid(UpdatePolicy.ANY_DEVICE, newer, newer + hour, now))
        var stored = 0L
        assertTrue(UpdatePolicy.notRolledBack(newer, stored))
        stored = UpdatePolicy.nextAcceptedIssuedAt(newer, stored)
        assertFalse(UpdatePolicy.notRolledBack(older, stored))
        assertTrue(UpdatePolicy.notRolledBack(newer, stored))
    }
}
