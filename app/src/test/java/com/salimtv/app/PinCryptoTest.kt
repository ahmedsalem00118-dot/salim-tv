package com.salimtv.app

import org.junit.Assert.*
import org.junit.Test
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class PinCryptoTest {
    private fun legacyHash(pin: String): String { // exactly what the old app version stored
        val salt = ByteArray(16) { it.toByte() }
        val h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 20000, 256)).encoded
        return salt.joinToString("") { "%02x".format(it) } + ":" + h.joinToString("") { "%02x".format(it) }
    }
    @Test fun newHashVerifies() { assertTrue(PinCrypto.verify("1234", PinCrypto.hash("1234"))) }
    @Test fun wrongPinFails() { assertFalse(PinCrypto.verify("1235", PinCrypto.hash("1234"))) }
    @Test fun saltIsRandom() { assertNotEquals(PinCrypto.hash("1234"), PinCrypto.hash("1234")) }
    @Test fun newHashIsV2() { assertTrue(PinCrypto.hash("1234").startsWith("v2:")); assertFalse(PinCrypto.isLegacy(PinCrypto.hash("1234"))) }
    @Test fun oldStoredPinStillWorks() { // no lockout for existing users
        val old = legacyHash("4821"); assertTrue(PinCrypto.isLegacy(old)); assertTrue(PinCrypto.verify("4821", old)); assertFalse(PinCrypto.verify("0000", old))
    }
    @Test fun garbageFailsClosed() { for (g in listOf("", "x", "zz:zz", "a:b:c", "v2:zz:zz", "v2:00")) assertFalse(PinCrypto.verify("1234", g)) }
    @Test fun newHashIsSlowEnough() { val h = PinCrypto.hash("1234"); val t = System.nanoTime(); PinCrypto.verify("0", h); assertTrue((System.nanoTime() - t) / 1_000_000 >= 20) }
}
