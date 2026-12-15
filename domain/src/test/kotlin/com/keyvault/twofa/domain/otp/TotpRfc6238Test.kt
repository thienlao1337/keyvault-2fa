package com.keyvault.twofa.domain.otp

import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.testutil.ascii
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** RFC 6238 Appendix B: T0 = 0, X = 30 s, 8 digits; seed length matches the hash output size. */
class TotpRfc6238Test {

    private fun seedFor(algorithm: OtpAlgorithm): ByteArray = when (algorithm) {
        OtpAlgorithm.SHA1 -> ascii("12345678901234567890")
        OtpAlgorithm.SHA256 -> ascii("12345678901234567890123456789012")
        OtpAlgorithm.SHA512 -> ascii("1234567890123456789012345678901234567890123456789012345678901234")
    }

    @ParameterizedTest(name = "T={0}s {2} -> {1}")
    @CsvSource(
        "59,          94287082, SHA1",
        "59,          46119246, SHA256",
        "59,          90693936, SHA512",
        "1111111109,  07081804, SHA1",
        "1111111109,  68084774, SHA256",
        "1111111109,  25091201, SHA512",
        "1111111111,  14050471, SHA1",
        "1111111111,  67062674, SHA256",
        "1111111111,  99943326, SHA512",
        "1234567890,  89005924, SHA1",
        "1234567890,  91819424, SHA256",
        "1234567890,  93441116, SHA512",
        "2000000000,  69279037, SHA1",
        "2000000000,  90698825, SHA256",
        "2000000000,  38618901, SHA512",
        "20000000000, 65353130, SHA1",
        "20000000000, 77737706, SHA256",
        "20000000000, 47863826, SHA512",
    )
    fun `RFC 6238 test vectors`(unixSeconds: Long, expected: String, algorithm: OtpAlgorithm) {
        val params = OtpParams(algorithm = algorithm, digits = 8, periodSeconds = 30)
        val code = Totp.generate(seedFor(algorithm), params, epochMillis = unixSeconds * 1_000)
        assertEquals(expected, code.value)
    }

    @ParameterizedTest(name = "T={0}s -> counter {1}")
    @CsvSource(
        "59, 1",
        "1111111109, 0x23523EC",
        "1111111111, 0x23523ED",
        "1234567890, 0x273EF07",
        "2000000000, 0x3F940AA",
        "20000000000, 0x27BC86AA",
    )
    fun `time step counter matches RFC 6238 table`(unixSeconds: Long, expectedCounter: String) {
        assertEquals(java.lang.Long.decode(expectedCounter), Totp.counterAt(unixSeconds * 1_000, 30))
    }

    @Test
    fun `remaining time counts down within the period`() {
        val params = OtpParams()
        val secret = seedFor(OtpAlgorithm.SHA1)
        assertEquals(30_000, Totp.generate(secret, params, 60_000).remainingMillis)
        assertEquals(1, Totp.generate(secret, params, 89_999).remainingMillis)
        assertEquals(5_500, Totp.generate(secret, params, 84_500).remainingMillis)
    }

    @Test
    fun `code changes exactly at the period boundary`() {
        val params = OtpParams()
        val secret = seedFor(OtpAlgorithm.SHA1)
        val before = Totp.generate(secret, params, 89_999)
        val after = Totp.generate(secret, params, 90_000)
        assertEquals(before.counter + 1, after.counter)
        assertNotEquals(before.value, after.value)
    }

    @Test
    fun `custom period changes the time step`() {
        assertEquals(1, Totp.counterAt(60_000, 60))
        assertEquals(2, Totp.counterAt(60_000, 30))
    }

    @Test
    fun `expiry warning starts in the last five seconds`() {
        val secret = seedFor(OtpAlgorithm.SHA1)
        assertFalse(Totp.generate(secret, OtpParams(), 84_999).isExpiringSoon())
        assertTrue(Totp.generate(secret, OtpParams(), 85_000).isExpiringSoon())
    }

    @Test
    fun `Secret overload produces the same code`() {
        val bytes = seedFor(OtpAlgorithm.SHA1)
        val params = OtpParams(digits = 8)
        assertEquals(
            Totp.generate(bytes, params, 59_000),
            Totp.generate(Secret(bytes), params, 59_000),
        )
    }
}
