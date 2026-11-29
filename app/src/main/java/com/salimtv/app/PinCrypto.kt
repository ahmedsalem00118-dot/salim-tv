package com.salimtv.app

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN hashing. v2 = PBKDF2-HMAC-SHA256, 210k rounds, random salt. Legacy = PBKDF2-HMAC-SHA1, 20k rounds ("salt:hash"). Old PINs keep working. */
object PinCrypto {
    private const val V2_ITER = 210_000
    private const val LEGACY_ITER = 20_000

    private fun pbkdf(pin: String, salt: ByteArray, algo: String, iter: Int): ByteArray =
        SecretKeyFactory.getInstance(algo).generateSecret(PBEKeySpec(pin.toCharArray(), salt, iter, 256)).encoded

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun unhex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    fun hash(pin: String): String {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        return "v2:" + hex(salt) + ":" + hex(pbkdf(pin, salt, "PBKDF2WithHmacSHA256", V2_ITER))
    }

    fun isLegacy(stored: String) = stored.isNotEmpty() && !stored.startsWith("v2:")

    fun verify(pin: String, stored: String): Boolean {
        return try {
            val p = stored.split(":")
            val salt: String; val want: String; val algo: String; val iter: Int
            if (p.size == 3 && p[0] == "v2") { salt = p[1]; want = p[2]; algo = "PBKDF2WithHmacSHA256"; iter = V2_ITER }
            else if (p.size == 2) { salt = p[0]; want = p[1]; algo = "PBKDF2WithHmacSHA1"; iter = LEGACY_ITER }
            else return false
            val got = hex(pbkdf(pin, unhex(salt), algo, iter))
            java.security.MessageDigest.isEqual(got.toByteArray(), want.toByteArray())
        } catch (e: Exception) { false }
    }
}
