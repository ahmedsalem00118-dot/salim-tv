package com.salimtv.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class LicenseVerifyTest {
    private val pub = Base64.getDecoder().decode("MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApqNyhW0KALEMItqm+i8DwSs4EweeektjDaxK8gJOZbMnjq6E77FzeFBRfQDU940ElLKWVcpFd3iGc9ixLSRmlD1qJ/EEHQa9KK0g7Rebk5GCCCWd1znsF5h1HFcoNAUUJVgAbS4KlqXhLL2D1qIdXiDEapguZ8ieFY6rJ6Wzx8WUGuDya7HkTklBPT9aH4jJuJGMnu+1kkyeZoe0gIO+hqYfLnBDuSMrj4X/sL8KFF4g4dyxW+c05MPVCrTdKatFooZoa1KBPSqHyUjvKShC5LDvNd+UzdUG3oSK8DZAcCjgxMh5kTTapkkc3gAveaslAqF+v3CPGKMNOCNwZmiO0QIDAQAB")
    private val payload = "{\"device_id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"state\":\"trial\",\"expires_at\":1797341547016,\"server_time\":1796045547016,\"valid_until\":1796304747016}"
    private val sig = Base64.getDecoder().decode("bcBEtIGJiyJtkGEMTjMa2r2aoJ13l9ek8ERKA9yFD1msWW4lIN4Ahwy0g2ngGrJavaw+gQT2nRt2YLwZgqZ+tQICMAkMVu5u1kDcdKJbgDUzWd82T9+JF27fCTkD+TV7J/U2gjZkyMdU6ZGdFWT7nbauROt1q5icyoXJAuRZEW7mc07BjmeikeCNenRhO4dvb1C0Zi3UzsOccbtsxzZ4Axmj/01lWxOiQXk9BFVa+CubYGXGDvy+3R2k278slFSu8HPv6yj47UWo+7dchrbqld+4fAWVAN4UHgInh92HERrcBS8Ik6esTmx9TamYYTPT4tDBzNXqdAraYoy9+2+zMw==")

    @Test fun serverSignedAnswerVerifies() = assertTrue(LicenseVerify.verify(payload.toByteArray(), sig, pub))
    @Test fun tamperedPayloadFails() = assertFalse(LicenseVerify.verify(payload.replace("trial", "active").toByteArray(), sig, pub))
    @Test fun garbageKeyFails() = assertFalse(LicenseVerify.verify(payload.toByteArray(), sig, ByteArray(10)))
}
