package com.keyvault.twofa.domain.otp

import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.testutil.ascii
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** RFC 4226 Appendix D. */
class HotpTest {
    private val secret = ascii("12345678901234567890")

    @ParameterizedTest(name = "counter {0} -> {1}")
    @CsvSource(
        "0, 755224", "1, 287082", "2, 359152", "3, 969429", "4, 338314",
        "5, 254676", "6, 287922", "7, 162583", "8, 399871", "9, 520489",
    )
    fun `RFC 4226 test vectors`(counter: Long, expected: String) {
        assertEquals(expected, Hotp.generate(secret, counter, digits = 6, algorithm = OtpAlgorithm.SHA1))
    }

    @Test
    fun `dynamic truncation matches RFC 4226 section 5_4 example`() {
        val hash = intArrayOf(
            0x1f, 0x86, 0x98, 0x69, 0x0e, 0x02, 0xca, 0x16, 0x61, 0x85,
            0x50, 0xef, 0x7f, 0x19, 0xda, 0x8e, 0x94, 0x5b, 0x55, 0x5a,
        ).map { it.toByte() }.toByteArray()
        assertEquals(0x50ef7f19, Hotp.dynamicTruncate(hash))
        assertEquals(872921, 0x50ef7f19 % 1_000_000)
    }

    @Test
    fun `codes are left padded with zeros`() {
        // RFC 6238 vector 1111111109 / SHA1 / 8 digits starts with a zero.
        assertEquals("07081804", Hotp.generate(secret, 37037036L, digits = 8))
    }

    @Test
    fun `invalid arguments are rejected`() {
        assertThrows<IllegalArgumentException> { Hotp.generate(ByteArray(0), 0, 6) }
        assertThrows<IllegalArgumentException> { Hotp.generate(secret, 0, 10) }
        assertThrows<IllegalArgumentException> { Hotp.generate(secret, 0, 0) }
    }
}
