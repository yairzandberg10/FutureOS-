package com.future.settings.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class UpdatePolicyTest {

    // נוצר ב-Node עם WebCrypto (אותו קוד כמו server/feedback/src/updates.js): חתימת r||s של 64 בתים
    private val serverPub =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAERbErD2qZhW7i0Rgh0IvnAVF30HtLhOVUPXctakZGiS9zyfvCvLMyKSVLKzCqazFDcK/IIJJzVNTUH+yPhn99Mg=="
    private val serverManifest =
        "{\"v\":1,\"device_id\":\"11111111-2222-3333-4444-555555555555\",\"issued_at\":1,\"expires_at\":2,\"updates\":[{\"notes_he\":\"תיקון\"}]}"
    private val serverSig =
        "GkuQBgd1S1XihIWLeRj27DUwr0ONS8vZH52gdEHm6n3S+xwFIdLN91ZZlJgCr7Qmulp9oOEywyGMb5WV7qJ8xg=="

    @Test
    fun verifiesASignatureMadeByWebCryptoOnTheServer() {
        assertTrue(UpdatePolicy.verifySignature(serverManifest, serverSig, serverPub))
    }

    @Test
    fun rejectsAChangedManifestWrongKeyAndGarbage() {
        assertFalse(UpdatePolicy.verifySignature(serverManifest.replace("תיקון", "תיקוו"), serverSig, serverPub))
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val otherPub = Base64.getEncoder().encodeToString(other.public.encoded)
        assertFalse(UpdatePolicy.verifySignature(serverManifest, serverSig, otherPub))
        assertFalse(UpdatePolicy.verifySignature(serverManifest, "not base64!", serverPub))
        assertFalse(UpdatePolicy.verifySignature(serverManifest, serverSig, ""))
    }

    @Test
    fun p1363ToDerRoundTripsWithManyRandomSignatures() {
        // r או s עם ביט עליון דולק, או עם אפסים מובילים - כל המקרים של קידוד DER
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val pub = Base64.getEncoder().encodeToString(pair.public.encoded)
        repeat(64) { i ->
            val text = "manifest $i"
            val raw = Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initSign(pair.private)
                update(text.toByteArray())
                sign()
            }
            assertEquals(64, raw.size)
            assertTrue("round $i", UpdatePolicy.verifySignature(text, Base64.getEncoder().encodeToString(raw), pub))
        }
    }

    @Test
    fun manifestMustBeForThisDeviceAndFresh() {
        val now = 1_000_000_000L
        val hour = 3_600_000L
        assertTrue(UpdatePolicy.manifestValid("a", "a", now, now + hour, now))
        assertFalse(UpdatePolicy.manifestValid("a", "b", now, now + hour, now))
        assertFalse("expired", UpdatePolicy.manifestValid("a", "a", now - 3 * hour, now - 2 * hour, now))
        assertFalse("from the future", UpdatePolicy.manifestValid("a", "a", now + 2 * hour, now + 3 * hour, now))
        assertTrue("small clock skew", UpdatePolicy.manifestValid("a", "a", now + 60_000, now + hour, now))
    }

    private fun offer(
        pkg: String = "com.future.camera",
        versionCode: Long = 20,
        size: Long = 2048,
        sha: String = "a".repeat(64),
        path: String = "update/download/12345678-1234-1234-1234-123456789abc",
        kind: String = "apk",
    ) = UpdatePolicy.Offer("12345678-1234-1234-1234-123456789abc", kind, pkg, versionCode, "1.20", size, sha, "", path)

    @Test
    fun offerRules() {
        assertNull(UpdatePolicy.checkOffer(offer(), 10))
        assertEquals(UpdatePolicy.Rejection.NotNewer, UpdatePolicy.checkOffer(offer(), 20))
        assertEquals(UpdatePolicy.Rejection.NotNewer, UpdatePolicy.checkOffer(offer(), 30))
        assertEquals(UpdatePolicy.Rejection.NotInstalled, UpdatePolicy.checkOffer(offer(), null))
        assertEquals(UpdatePolicy.Rejection.NotFuturePackage, UpdatePolicy.checkOffer(offer(pkg = "com.evil.camera"), 1))
        assertEquals(UpdatePolicy.Rejection.NotFuturePackage, UpdatePolicy.checkOffer(offer(pkg = "com.future.Camera"), 1))
        assertEquals(UpdatePolicy.Rejection.BadSize, UpdatePolicy.checkOffer(offer(size = 0), 1))
        assertEquals(UpdatePolicy.Rejection.BadSize, UpdatePolicy.checkOffer(offer(size = UpdatePolicy.MAX_SIZE + 1), 1))
        assertEquals(UpdatePolicy.Rejection.BadHash, UpdatePolicy.checkOffer(offer(sha = "A".repeat(64)), 1))
        assertEquals(UpdatePolicy.Rejection.BadPath, UpdatePolicy.checkOffer(offer(path = "https://evil.example/x.apk"), 1))
        assertEquals(UpdatePolicy.Rejection.BadPath, UpdatePolicy.checkOffer(offer(path = "update/download/../../admin"), 1))
        assertEquals(UpdatePolicy.Rejection.UnsupportedKind, UpdatePolicy.checkOffer(offer(kind = "ota"), 1))
    }

    /** The list may bring a new app only when the app itself names it. Everything else about it is checked the same. */
    @Test
    fun onlyTheSetupMayBeNew() {
        assertNull(UpdatePolicy.checkOffer(offer(pkg = "com.future.setup"), null))
        assertNull(UpdatePolicy.checkOffer(offer(pkg = "com.future.setup"), 10))
        assertEquals(UpdatePolicy.Rejection.NotNewer, UpdatePolicy.checkOffer(offer(pkg = "com.future.setup"), 20))
        assertEquals(UpdatePolicy.Rejection.NotInstalled, UpdatePolicy.checkOffer(offer(pkg = "com.future.terminal"), null))
        assertEquals(UpdatePolicy.Rejection.BadHash, UpdatePolicy.checkOffer(offer(pkg = "com.future.setup", sha = "x"), null))
        assertEquals(UpdatePolicy.Rejection.BadPath, UpdatePolicy.checkOffer(offer(pkg = "com.future.setup", path = "https://evil.example/x.apk"), null))
        assertEquals(setOf("com.future.setup"), UpdatePolicy.NEW_APPS.keys)
    }

    @Test
    fun distOffersOnlyFromTheReleaseOfThisRepo() {
        val ok = "https://github.com/yairzandberg10/FutureOS-/releases/download/apks/Camera-205.apk"
        assertNull(UpdatePolicy.checkOffer(offer(path = ok), 1))
        assertTrue(UpdatePolicy.isDistOffer(offer(path = ok)))
        assertFalse(UpdatePolicy.isDistOffer(offer()))
        assertEquals(ok, UpdatePolicy.downloadUrl(null, offer(path = ok)))
        assertEquals(ok, UpdatePolicy.downloadUrl("https://api.example/v1", offer(path = ok)))
        // בלי שרת, הצעה עם נתיב של שרת לא יורדת משום מקום
        assertNull(UpdatePolicy.downloadUrl(null, offer()))
        // ריפו הקבצים הציבורי (כשריפו הקוד יהיה פרטי)
        val mirror = "https://github.com/yairzandberg10/FutureOS-releases/releases/download/apks/Camera-205.apk"
        assertNull(UpdatePolicy.checkOffer(offer(path = mirror), 1))
        assertTrue(UpdatePolicy.isDistOffer(offer(path = mirror)))
        assertEquals(mirror, UpdatePolicy.downloadUrl(null, offer(path = mirror)))
        for (bad in listOf(
            "http://github.com/yairzandberg10/FutureOS-/releases/download/apks/Camera-205.apk",
            "https://github.com/someone/FutureOS-/releases/download/apks/Camera-205.apk",
            "https://github.com/yairzandberg10/FutureOS-/releases/download/apks/../x.apk",
            "https://github.com/yairzandberg10/FutureOS-/releases/download/apks/a/b.apk",
            "https://github.com.evil.example/yairzandberg10/FutureOS-/releases/download/apks/Camera-205.apk",
            "https://github.com/yairzandberg10/FutureOS-/releases/download/apks/Camera-205.apk?x=1",
            "https://github.com/yairzandberg10/FutureOS-releasesx/releases/download/apks/Camera-205.apk",
            "https://github.com/yairzandberg10/FutureOS-other/releases/download/apks/Camera-205.apk",
            "https://github.com/yairzandberg10/FutureOS-releases/releases/download/other/Camera-205.apk",
            "https://github.com/someone/FutureOS-releases/releases/download/apks/Camera-205.apk",
        )) {
            assertEquals(bad, UpdatePolicy.Rejection.BadPath, UpdatePolicy.checkOffer(offer(path = bad), 1))
            assertFalse(bad, UpdatePolicy.isDistOffer(offer(path = bad)))
        }
    }

    /** וקטור שנוצר ב-dist/lib.mjs (Node) עם seed של בדיקה: החתימה של אתר ההפצה עוברת אימות בטלפון. */
    @Test
    fun signatureFromTheDistSiteVerifies() {
        val pub = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEqZgWNJMTOUAdvzwx5vfLcfiA7+JVPdliWRPGZDgDhwvdNNELJNDQsOq5ZkGpHfo8UocreE7ZXvzdnHYHkU+ESw=="
        val manifest = "{\"v\":1,\"device_id\":\"*\",\"issued_at\":1800000000000,\"expires_at\":1831536000000,\"updates\":[{\"release_id\":\"com.future.camera-205\",\"kind\":\"apk\",\"pkg\":\"com.future.camera\",\"version_code\":205,\"version_name\":\"1.0\",\"size\":2048,\"sha256\":\"" +
            "a".repeat(64) +
            "\",\"notes_he\":\"\",\"path\":\"https://github.com/yairzandberg10/FutureOS-/releases/download/apks/Camera-205.apk\"}]}"
        val sig = "MEUCIFt/uQrzATtVjoaq6sHsbM7jUGhtFsbYHy2s8VGjKQLXAiEApsc+dmInz0kGVwmL+WOnZe3aHDREbjT0UmQzTmqsLhY="
        assertTrue(UpdatePolicy.verifySignature(manifest, sig, pub))
        assertFalse(UpdatePolicy.verifySignature(manifest.replace("205", "206"), sig, pub))
    }

    @Test
    fun distManifestIsForEveryDeviceAndStillExpires() {
        val now = 1_800_000_000_000L
        val year = 365L * 24 * 3600 * 1000
        assertTrue(UpdatePolicy.distManifestValid("*", now, now + year, now))
        assertFalse("a device manifest is not a dist manifest", UpdatePolicy.distManifestValid("abc", now, now + year, now))
        assertFalse("expired", UpdatePolicy.distManifestValid("*", now - 2 * year, now - year, now))
        assertFalse("from the future", UpdatePolicy.distManifestValid("*", now + year, now + 2 * year, now))
        // ולהפך: manifest של אתר ההפצה לא עובר כ-manifest של מכשיר
        assertFalse(UpdatePolicy.manifestValid("*", "abc", now, now + year, now))
    }

    @Test
    fun downloadStaysOnOurServerAndOnHttps() {
        assertEquals(
            "https://api.example/v1/update/download/12345678-1234-1234-1234-123456789abc",
            UpdatePolicy.downloadUrl("https://api.example/v1/", offer()),
        )
        assertNull(UpdatePolicy.downloadUrl("https://api.example/v1", offer(path = "//evil.example/a")))
        assertTrue(UpdatePolicy.transportAllowed("https://api.example/v1/x", debug = false))
        assertFalse(UpdatePolicy.transportAllowed("http://api.example/v1/x", debug = false))
        assertFalse(UpdatePolicy.transportAllowed("http://127.0.0.1:8787/v1/x", debug = false))
        assertTrue(UpdatePolicy.transportAllowed("http://127.0.0.1:8787/v1/x", debug = true))
        assertFalse(UpdatePolicy.transportAllowed("http://127.0.0.1.evil.example/v1", debug = true))
    }

    @Test
    fun signersMustMatchExactlyAndNeverEmpty() {
        assertTrue(UpdatePolicy.sameSigners(setOf("a"), setOf("a")))
        assertFalse(UpdatePolicy.sameSigners(setOf("a"), setOf("b")))
        assertFalse(UpdatePolicy.sameSigners(setOf("a", "b"), setOf("a")))
        assertFalse(UpdatePolicy.sameSigners(emptySet(), emptySet()))
    }

    @Test
    fun sha256Hex() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            UpdatePolicy.sha256Hex(ByteArray(0)),
        )
    }
}
