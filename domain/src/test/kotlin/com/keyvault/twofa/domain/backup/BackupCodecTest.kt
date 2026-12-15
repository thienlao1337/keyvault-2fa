package com.keyvault.twofa.domain.backup

import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.Base32
import com.keyvault.twofa.domain.testutil.ascii
import com.keyvault.twofa.domain.testutil.assertFailure
import com.keyvault.twofa.domain.testutil.assertSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Base64

class BackupCodecTest {
    // Minimum allowed iterations keeps the suite fast; the default (600k) is covered by one test.
    private val codec = BackupCodec(BackupCrypto(iterations = 100_000))
    private val password = "correct horse battery".toCharArray()
    private val json = Json

    private val accounts = listOf(
        Account(1, "GitHub", "alice@example.com", Secret(ascii("12345678901234567890")), OtpParams(), 1_700_000_000_000),
        Account(
            2, "Банк", "张三+work@example.com", Secret(ByteArray(32) { (it * 7).toByte() }),
            OtpParams(OtpAlgorithm.SHA512, 8, 60), 1_700_000_100_000,
        ),
    )

    private fun envelopeOf(content: String) = json.decodeFromString(BackupEnvelope.serializer(), content)
    private fun contentOf(envelope: BackupEnvelope) = json.encodeToString(BackupEnvelope.serializer(), envelope)

    @Nested
    inner class RoundTrip {
        @Test
        fun `export then import restores every field`() {
            val content = codec.encode(accounts, password, nowMillis = 42L)
            val restored = codec.decode(content, password).assertSuccess()

            assertEquals(accounts.size, restored.size)
            accounts.zip(restored).forEach { (original, copy) ->
                assertEquals(original.issuer, copy.issuer)
                assertEquals(original.accountName, copy.accountName)
                assertEquals(original.secret, copy.secret)
                assertEquals(original.params, copy.params)
                assertEquals(original.createdAtMillis, copy.createdAtMillis)
            }
        }

        @Test
        fun `round trip works with the production iteration count`() {
            val productionCodec = BackupCodec()
            val content = productionCodec.encode(accounts.take(1), password, 0L)
            assertEquals(BackupFormat.DEFAULT_ITERATIONS, envelopeOf(content).kdf.iterations)
            assertEquals(1, productionCodec.decode(content, password).assertSuccess().size)
        }

        @Test
        fun `empty account list round trips`() {
            assertEquals(emptyList<Any>(), codec.decode(codec.encode(emptyList(), password, 0), password).assertSuccess())
        }

        @Test
        fun `non ASCII password works`() {
            val pwd = "пароль-密码-🔐".toCharArray()
            assertEquals(2, codec.decode(codec.encode(accounts, pwd, 0), pwd).assertSuccess().size)
        }
    }

    @Nested
    inner class EnvelopeShape {
        @Test
        fun `envelope has the documented v1 header`() {
            val envelope = envelopeOf(codec.encode(accounts, password, nowMillis = 1234L))
            assertEquals("kv2fa", envelope.format)
            assertEquals(1, envelope.version)
            assertEquals(1234L, envelope.createdAt)
            assertEquals(KdfParams("PBKDF2WithHmacSHA256", 100_000, envelope.kdf.salt, 256), envelope.kdf)
            assertEquals(CipherParams("AES/GCM/NoPadding", envelope.cipher.iv, 128), envelope.cipher)
            assertEquals(16, Base64.getDecoder().decode(envelope.kdf.salt).size)
            assertEquals(12, Base64.getDecoder().decode(envelope.cipher.iv).size)
        }

        @Test
        fun `file contains no plaintext secrets or labels`() {
            val content = codec.encode(accounts, password, 0)
            val secretB32 = Base32.encode(ascii("12345678901234567890"))
            listOf(secretB32, "alice@example.com", "GitHub").forEach { assertFalse(it in content, it) }
        }

        @Test
        fun `every export uses a fresh salt and IV`() {
            val a = envelopeOf(codec.encode(accounts, password, 0))
            val b = envelopeOf(codec.encode(accounts, password, 0))
            assertNotEquals(a.kdf.salt, b.kdf.salt)
            assertNotEquals(a.cipher.iv, b.cipher.iv)
            assertNotEquals(a.payload, b.payload)
        }

        @Test
        fun `short password is refused at export`() {
            assertThrows<IllegalArgumentException> { codec.encode(accounts, "1234567".toCharArray(), 0) }
        }
    }

    @Nested
    inner class Failures {
        private val content = codec.encode(accounts, password, nowMillis = 1_000L)

        @Test
        fun `wrong password fails`() {
            assertEquals(
                BackupError.WrongPasswordOrCorrupted,
                codec.decode(content, "correct horse battery!".toCharArray()).assertFailure(),
            )
        }

        @Test
        fun `flipped ciphertext bit fails authentication`() {
            val envelope = envelopeOf(content)
            val bytes = Base64.getDecoder().decode(envelope.payload).also { it[3] = (it[3].toInt() xor 0x01).toByte() }
            val tampered = contentOf(envelope.copy(payload = Base64.getEncoder().encodeToString(bytes)))
            assertEquals(BackupError.WrongPasswordOrCorrupted, codec.decode(tampered, password).assertFailure())
        }

        @Test
        fun `edited header field fails authentication (AAD)`() {
            val tampered = contentOf(envelopeOf(content).copy(createdAt = 2_000L))
            assertEquals(BackupError.WrongPasswordOrCorrupted, codec.decode(tampered, password).assertFailure())
        }

        @Test
        fun `iterations outside the allowed range are refused before key derivation`() {
            val envelope = envelopeOf(content)
            listOf(1_000, 50_000_000).forEach { iterations ->
                val tampered = contentOf(envelope.copy(kdf = envelope.kdf.copy(iterations = iterations)))
                assertEquals(BackupError.KdfParamsOutOfRange, codec.decode(tampered, password).assertFailure())
            }
        }

        @Test
        fun `future version is reported as unsupported`() {
            val root = json.parseToJsonElement(content).jsonObject
            val v2 = JsonObject(root + ("version" to JsonPrimitive(2)) - "kdf")
            assertEquals(BackupError.UnsupportedVersion(2), codec.decode(v2.toString(), password).assertFailure())
        }

        @Test
        fun `other file formats are rejected`() {
            assertEquals(
                BackupError.UnsupportedFormat,
                codec.decode("""{"format":"aegis","version":1}""", password).assertFailure(),
            )
            val envelope = envelopeOf(content)
            val weakCipher = contentOf(envelope.copy(cipher = envelope.cipher.copy(algorithm = "AES/CBC/PKCS5Padding")))
            assertEquals(BackupError.UnsupportedFormat, codec.decode(weakCipher, password).assertFailure())
        }

        @Test
        fun `malformed files are rejected`() {
            listOf("", "not json", "[]", """{"format":"kv2fa","version":1}""").forEach { input ->
                assertEquals(BackupError.MalformedFile, codec.decode(input, password).assertFailure(), input)
            }
            val envelope = envelopeOf(content)
            assertEquals(
                BackupError.MalformedFile,
                codec.decode(contentOf(envelope.copy(cipher = envelope.cipher.copy(iv = "AAAA"))), password).assertFailure(),
            )
            assertEquals(
                BackupError.MalformedFile,
                codec.decode(contentOf(envelope.copy(payload = "%%%")), password).assertFailure(),
            )
        }

        @Test
        fun `oversized input is rejected without parsing`() {
            val huge = " ".repeat(BackupFormat.MAX_FILE_CHARS + 1)
            assertEquals(BackupError.FileTooLarge, codec.decode(huge, password).assertFailure())
        }

        @Test
        fun `invalid entry inside an authentic payload is reported by index`() {
            val crypto = BackupCrypto(iterations = 100_000)
            val payload = """{"version":1,"accounts":[
                {"issuer":"A","accountName":"a","secret":"JBSWY3DPEHPK3PXP","algorithm":"SHA1","digits":6,"period":30},
                {"issuer":"B","accountName":"b","secret":"JBSWY3DPEHPK3PXP","algorithm":"SHA1","digits":7,"period":30}
            ]}"""
            val envelope = crypto.encrypt(payload.toByteArray(), password, 0)
            assertEquals(BackupError.InvalidEntry(1), codec.decode(contentOf(envelope), password).assertFailure())
        }
    }
}
