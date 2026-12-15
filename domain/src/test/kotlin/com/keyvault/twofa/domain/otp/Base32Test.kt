package com.keyvault.twofa.domain.otp

import com.keyvault.twofa.domain.testutil.ascii
import com.keyvault.twofa.domain.testutil.assertFailure
import com.keyvault.twofa.domain.testutil.assertSuccess
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class Base32Test {

    @Nested
    inner class Rfc4648Vectors {
        @ParameterizedTest(name = "\"{0}\" -> {1}")
        @CsvSource(
            "f, MY======",
            "fo, MZXQ====",
            "foo, MZXW6===",
            "foob, MZXW6YQ=",
            "fooba, MZXW6YTB",
            "foobar, MZXW6YTBOI======",
        )
        fun `encode and decode RFC 4648 section 10 vectors`(plain: String, encoded: String) {
            assertEquals(encoded, Base32.encode(ascii(plain), withPadding = true))
            assertArrayEquals(ascii(plain), Base32.decode(encoded).assertSuccess())
        }

        @Test
        fun `empty input encodes to empty string`() {
            assertEquals("", Base32.encode(ByteArray(0), withPadding = true))
        }

        @Test
        fun `encode without padding drops trailing equals signs`() {
            assertEquals("MZXW6YTBOI", Base32.encode(ascii("foobar")))
        }

        @Test
        fun `round trip of all byte values`() {
            val bytes = ByteArray(256) { it.toByte() }
            assertArrayEquals(bytes, Base32.decode(Base32.encode(bytes)).assertSuccess())
        }
    }

    @Nested
    inner class LenientInput {

        @Test
        fun `lowercase is accepted`() {
            assertArrayEquals(ascii("foobar"), Base32.decode("mzxw6ytboi").assertSuccess())
        }

        @Test
        fun `mixed case is accepted`() {
            assertArrayEquals(ascii("foobar"), Base32.decode("MzXw6YtBoI").assertSuccess())
        }

        @Test
        fun `spaces tabs newlines and hyphens are ignored`() {
            assertArrayEquals(ascii("foobar"), Base32.decode(" MZXW 6YTB\tOI\n").assertSuccess())
            assertArrayEquals(ascii("foobar"), Base32.decode("mzxw-6ytb-oi").assertSuccess())
        }

        @Test
        fun `missing padding is accepted`() {
            assertArrayEquals(ascii("f"), Base32.decode("MY").assertSuccess())
            assertArrayEquals(ascii("foob"), Base32.decode("MZXW6YQ").assertSuccess())
        }

        @Test
        fun `typical 16 char Google style secret decodes to 10 bytes`() {
            assertEquals(10, Base32.decode("JBSWY3DPEHPK3PXP").assertSuccess().size)
        }

        @Test
        fun `padding may be separated by spaces`() {
            assertArrayEquals(ascii("f"), Base32.decode("MY== ====").assertSuccess())
        }
    }

    @Nested
    inner class Rejections {
        @ParameterizedTest(name = "\"{0}\" rejects ''{1}'' at {2}")
        @CsvSource(
            "MZXW1YTB, 1, 4",
            "MZXW0YTB, 0, 4",
            "MZXW8YTB, 8, 4",
            "MZXW!YTB, !, 4",
            "' MZ_W', _, 3",
        )
        fun `characters outside the alphabet are rejected with their position`(input: String, char: Char, index: Int) {
            assertEquals(Base32Error.InvalidChar(char, index), Base32.decode(input).assertFailure())
        }

        @Test
        fun `non ASCII characters are rejected`() {
            assertEquals(Base32Error.InvalidChar('É', 2), Base32.decode("MZÉW").assertFailure())
        }

        @Test
        fun `data after padding is rejected`() {
            assertEquals(Base32Error.InvalidChar('A', 4), Base32.decode("MY==A===").assertFailure())
        }

        @ParameterizedTest
        @ValueSource(strings = ["A", "ABC", "ABCDEF", "ABCDEFGHA"])
        fun `impossible lengths are rejected`(input: String) {
            assertEquals(Base32Error.InvalidLength, Base32.decode(input).assertFailure())
        }

        @ParameterizedTest
        @ValueSource(strings = ["MY=", "MY=====", "MZXW6YTB========", "MZXQ======"])
        fun `wrong amount of padding is rejected`(input: String) {
            assertEquals(Base32Error.InvalidPadding, Base32.decode(input).assertFailure())
        }

        @ParameterizedTest
        @ValueSource(strings = ["", "   ", " - \n"])
        fun `blank input is Empty`(input: String) {
            assertEquals(Base32Error.Empty, Base32.decode(input).assertFailure())
        }

        @Test
        fun `padding only is InvalidPadding`() {
            assertEquals(Base32Error.InvalidPadding, Base32.decode("========").assertFailure())
        }
    }

    @Nested
    inner class SecretRules {
        @Test
        fun `secret shorter than 80 bits is rejected`() {
            assertEquals(Base32Error.TooShort(10, 5), Base32.decodeSecret("MZXW6YTB").assertFailure())
        }

        @Test
        fun `80 bit secret is accepted`() {
            assertEquals(10, Base32.decodeSecret("jbsw y3dp ehpk 3pxp").assertSuccess().size)
        }

        @Test
        fun `decodeSecret propagates format errors`() {
            assertEquals(Base32Error.InvalidChar('1', 0), Base32.decodeSecret("1BSWY3DPEHPK3PXP").assertFailure())
        }
    }
}
