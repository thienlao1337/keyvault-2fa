package com.keyvault.twofa.domain.uri

import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.Base32
import com.keyvault.twofa.domain.otp.Base32Error
import com.keyvault.twofa.domain.testutil.assertFailure
import com.keyvault.twofa.domain.testutil.assertSuccess
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class OtpAuthUriParserTest {
    private val secretB32 = "JBSWY3DPEHPK3PXP"
    private val secret = Secret(Base32.decode(secretB32).assertSuccess())

    @Nested
    inner class Valid {
        @Test
        fun `canonical example with issuer in label and parameter`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/Example:alice@google.com?secret=$secretB32&issuer=Example")
                .assertSuccess()
            assertEquals("Example", account.issuer)
            assertEquals("alice@google.com", account.accountName)
            assertEquals(secret, account.secret)
            assertEquals(OtpParams(), account.params)
        }

        @Test
        fun `missing issuer leaves issuer empty`() {
            val account = OtpAuthUriParser.parse("otpauth://totp/alice@google.com?secret=$secretB32").assertSuccess()
            assertEquals("", account.issuer)
            assertEquals("alice@google.com", account.accountName)
        }

        @Test
        fun `issuer only in label prefix is used`() {
            val account = OtpAuthUriParser.parse("otpauth://totp/ACME:bob?secret=$secretB32").assertSuccess()
            assertEquals("ACME", account.issuer)
            assertEquals("bob", account.accountName)
        }

        @Test
        fun `issuer parameter wins over label prefix`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/Old%20Name:bob?secret=$secretB32&issuer=New%20Name")
                .assertSuccess()
            assertEquals("New Name", account.issuer)
        }

        @Test
        fun `issuer only, without account name, is accepted`() {
            val account = OtpAuthUriParser.parse("otpauth://totp/?secret=$secretB32&issuer=Acme").assertSuccess()
            assertEquals("Acme", account.issuer)
            assertEquals("", account.accountName)
        }

        @Test
        fun `URL encoded label is decoded`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/ACME%20Co%3A%20john.doe%40email.com?secret=$secretB32")
                .assertSuccess()
            assertEquals("ACME Co", account.issuer)
            assertEquals("john.doe@email.com", account.accountName)
        }

        @Test
        fun `UTF-8 percent encoded label is decoded`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/%D0%91%D0%B0%D0%BD%D0%BA:%E5%BC%A0%E4%B8%89?secret=$secretB32")
                .assertSuccess()
            assertEquals("Банк", account.issuer)
            assertEquals("张三", account.accountName)
        }

        @Test
        fun `plus in label stays literal but means space in query`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/alice+work@gmail.com?secret=$secretB32&issuer=Big+Corp")
                .assertSuccess()
            assertEquals("alice+work@gmail.com", account.accountName)
            assertEquals("Big Corp", account.issuer)
        }

        @Test
        fun `unencoded spaces in label are tolerated`() {
            val account = OtpAuthUriParser.parse("otpauth://totp/My Bank:Jane Doe?secret=$secretB32").assertSuccess()
            assertEquals("My Bank", account.issuer)
            assertEquals("Jane Doe", account.accountName)
        }

        @Test
        fun `custom algorithm digits and period`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/X:y?secret=$secretB32&algorithm=SHA512&digits=8&period=60")
                .assertSuccess()
            assertEquals(OtpParams(OtpAlgorithm.SHA512, 8, 60), account.params)
        }

        @Test
        fun `scheme type and parameter names are case insensitive`() {
            val account = OtpAuthUriParser
                .parse("OTPAUTH://TOTP/X:y?SECRET=${secretB32.lowercase()}&Algorithm=sha256&DIGITS=8")
                .assertSuccess()
            assertEquals(OtpParams(OtpAlgorithm.SHA256, 8, 30), account.params)
            assertEquals(secret, account.secret)
        }

        @Test
        fun `padded secret is accepted`() {
            val bytes = ByteArray(11) { it.toByte() }
            val padded = Base32.encode(bytes, withPadding = true)
            assertEquals(true, padded.endsWith("="))
            val account = OtpAuthUriParser.parse("otpauth://totp/X:y?secret=$padded").assertSuccess()
            assertEquals(Secret(bytes), account.secret)
        }

        @Test
        fun `surrounding whitespace, fragment and unknown params are ignored`() {
            val account = OtpAuthUriParser
                .parse("  otpauth://totp/X:y?image=https%3A%2F%2Fx.io%2Fa.png&secret=$secretB32&foo#frag \n")
                .assertSuccess()
            assertEquals("X", account.issuer)
            assertEquals("y", account.accountName)
            assertEquals(secret, account.secret)
        }

        @Test
        fun `first occurrence of a repeated parameter wins`() {
            val account = OtpAuthUriParser
                .parse("otpauth://totp/X:y?secret=$secretB32&digits=8&digits=6")
                .assertSuccess()
            assertEquals(8, account.params.digits)
        }
    }

    @Nested
    inner class Invalid {
        @ParameterizedTest
        @ValueSource(strings = ["", "https://example.com", "otpauth:/totp/x?secret=JBSWY3DPEHPK3PXP", "JBSWY3DPEHPK3PXP"])
        fun `non otpauth input`(input: String) {
            assertEquals(OtpAuthParseError.NotOtpAuthUri, OtpAuthUriParser.parse(input).assertFailure())
        }

        @Test
        fun `hotp is not supported`() {
            assertEquals(
                OtpAuthParseError.UnsupportedType("hotp"),
                OtpAuthUriParser.parse("otpauth://hotp/X:y?secret=$secretB32&counter=0").assertFailure(),
            )
        }

        @Test
        fun `missing path separator is malformed`() {
            assertEquals(OtpAuthParseError.Malformed, OtpAuthUriParser.parse("otpauth://totp").assertFailure())
        }

        @ParameterizedTest
        @ValueSource(strings = ["otpauth://totp/a%2?secret=X", "otpauth://totp/a%G1?secret=X", "otpauth://totp/%C3%28?secret=X"])
        fun `broken percent encoding or invalid UTF-8 is malformed`(input: String) {
            assertEquals(OtpAuthParseError.Malformed, OtpAuthUriParser.parse(input).assertFailure())
        }

        @Test
        fun `missing or blank secret`() {
            assertEquals(OtpAuthParseError.MissingSecret, OtpAuthUriParser.parse("otpauth://totp/X:y?issuer=X").assertFailure())
            assertEquals(OtpAuthParseError.MissingSecret, OtpAuthUriParser.parse("otpauth://totp/X:y?secret=").assertFailure())
        }

        @Test
        fun `invalid secret carries the Base32 reason`() {
            assertEquals(
                OtpAuthParseError.InvalidSecret(Base32Error.InvalidChar('1', 4)),
                OtpAuthUriParser.parse("otpauth://totp/X:y?secret=JBSW1").assertFailure(),
            )
            assertEquals(
                OtpAuthParseError.InvalidSecret(Base32Error.TooShort(10, 5)),
                OtpAuthUriParser.parse("otpauth://totp/X:y?secret=MZXW6YTB").assertFailure(),
            )
        }

        @Test
        fun `unsupported algorithm`() {
            assertEquals(
                OtpAuthParseError.UnsupportedAlgorithm("MD5"),
                OtpAuthUriParser.parse("otpauth://totp/X:y?secret=$secretB32&algorithm=MD5").assertFailure(),
            )
        }

        @ParameterizedTest
        @ValueSource(strings = ["7", "5", "abc", ""])
        fun `unsupported digits`(digits: String) {
            assertEquals(
                OtpAuthParseError.InvalidDigits(digits),
                OtpAuthUriParser.parse("otpauth://totp/X:y?secret=$secretB32&digits=$digits").assertFailure(),
            )
        }

        @ParameterizedTest
        @ValueSource(strings = ["0", "-30", "9", "301", "thirty"])
        fun `invalid period`(period: String) {
            assertEquals(
                OtpAuthParseError.InvalidPeriod(period),
                OtpAuthUriParser.parse("otpauth://totp/X:y?secret=$secretB32&period=$period").assertFailure(),
            )
        }

        @Test
        fun `no issuer and no account name`() {
            assertEquals(OtpAuthParseError.MissingLabel, OtpAuthUriParser.parse("otpauth://totp/?secret=$secretB32").assertFailure())
            assertEquals(OtpAuthParseError.MissingLabel, OtpAuthUriParser.parse("otpauth://totp/%20:%20?secret=$secretB32").assertFailure())
        }

        @Test
        fun `overly long label`() {
            val long = "a".repeat(129)
            assertEquals(OtpAuthParseError.LabelTooLong, OtpAuthUriParser.parse("otpauth://totp/$long?secret=$secretB32").assertFailure())
        }
    }

    @Test
    fun `percentDecode helper`() {
        assertEquals("a b", OtpAuthUriParser.percentDecode("a%20b", plusAsSpace = false))
        assertEquals("a+b", OtpAuthUriParser.percentDecode("a+b", plusAsSpace = false))
        assertEquals("a b", OtpAuthUriParser.percentDecode("a+b", plusAsSpace = true))
        assertNull(OtpAuthUriParser.percentDecode("%", plusAsSpace = false))
    }
}
