package com.future.transfer.protocol

import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Standard pieces only (P-256 ECDH, HKDF-SHA256, HMAC-SHA256), the same on Android and in CryptoKit. */
internal object Crypto {
    fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

    fun encodePublic(key: ECPublicKey): ByteArray =
        byteArrayOf(4) + fixed(key.w.affineX) + fixed(key.w.affineY)

    fun decodePublic(bytes: ByteArray, params: ECParameterSpec): ECPublicKey {
        require(bytes.size == 65 && bytes[0].toInt() == 4) { "bad public key" }
        val x = BigInteger(1, bytes.copyOfRange(1, 33))
        val y = BigInteger(1, bytes.copyOfRange(33, 65))
        // A point that is not on the curve can leak the private key, so it is checked here on every platform.
        val p = (params.curve.field as ECFieldFp).p
        val right = (x.pow(3) + params.curve.a * x + params.curve.b).mod(p)
        require(x < p && y < p && (y * y).mod(p) == right) { "public key is not on the curve" }
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), params)) as ECPublicKey
    }

    fun ecdh(mine: KeyPair, theirs: ECPublicKey): ByteArray = KeyAgreement.getInstance("ECDH").run {
        init(mine.private)
        doPhase(theirs, true)
        generateSecret()
    }

    private fun fixed(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        val out = ByteArray(32)
        val n = minOf(32, raw.size)
        System.arraycopy(raw, raw.size - n, out, 32 - n, n)
        return out
    }

    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        parts.forEach { update(it) }
        doFinal()
    }

    fun hkdf(salt: ByteArray, ikm: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(salt, ikm)
        val out = ByteArray(length)
        var block = ByteArray(0)
        var done = 0
        var i = 1
        while (done < length) {
            block = hmac(prk, block, info, byteArrayOf(i.toByte()))
            val n = minOf(block.size, length - done)
            System.arraycopy(block, 0, out, done, n)
            done += n
            i++
        }
        return out
    }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
