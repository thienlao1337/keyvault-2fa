package com.keyvault.twofa.domain.backup

import com.keyvault.twofa.domain.result.DomainResult
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based authenticated encryption: PBKDF2-HMAC-SHA256 → AES-256-GCM.
 *
 * A fresh random salt and IV are used for every [encrypt]. The canonical header
 * ([associatedData]) is bound as AAD, so editing any header field (e.g. lowering iterations)
 * makes decryption fail instead of silently weakening the file.
 * Only JCA algorithms available on Android API 26+ are used.
 */
class BackupCrypto(
    private val random: SecureRandom = SecureRandom(),
    private val iterations: Int = BackupFormat.DEFAULT_ITERATIONS,
) {
    init {
        require(iterations in BackupFormat.ITERATION_RANGE) { "iterations out of range" }
    }

    fun encrypt(plaintext: ByteArray, password: CharArray, createdAtMillis: Long): BackupEnvelope {
        val salt = ByteArray(BackupFormat.SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(BackupFormat.IV_BYTES).also(random::nextBytes)
        val header = BackupEnvelope(
            format = BackupFormat.FORMAT,
            version = BackupFormat.VERSION,
            createdAt = createdAtMillis,
            kdf = KdfParams(BackupFormat.KDF_ALGORITHM, iterations, b64(salt), BackupFormat.KEY_BITS),
            cipher = CipherParams(BackupFormat.CIPHER_ALGORITHM, b64(iv), BackupFormat.TAG_BITS),
            payload = "",
        )
        val cipher = newCipher(Cipher.ENCRYPT_MODE, password, salt, iterations, iv)
        cipher.updateAAD(header.associatedData())
        return header.copy(payload = b64(cipher.doFinal(plaintext)))
    }

    fun decrypt(envelope: BackupEnvelope, password: CharArray): DomainResult<ByteArray, BackupError> {
        if (envelope.format != BackupFormat.FORMAT) return fail(BackupError.UnsupportedFormat)
        if (envelope.version != BackupFormat.VERSION) return fail(BackupError.UnsupportedVersion(envelope.version))
        if (envelope.kdf.algorithm != BackupFormat.KDF_ALGORITHM ||
            envelope.kdf.keyLengthBits != BackupFormat.KEY_BITS ||
            envelope.cipher.algorithm != BackupFormat.CIPHER_ALGORITHM ||
            envelope.cipher.tagLengthBits != BackupFormat.TAG_BITS
        ) {
            return fail(BackupError.UnsupportedFormat)
        }
        if (envelope.kdf.iterations !in BackupFormat.ITERATION_RANGE) return fail(BackupError.KdfParamsOutOfRange)

        val salt = unb64(envelope.kdf.salt)?.takeIf { it.size >= BackupFormat.SALT_BYTES }
            ?: return fail(BackupError.MalformedFile)
        val iv = unb64(envelope.cipher.iv)?.takeIf { it.size == BackupFormat.IV_BYTES }
            ?: return fail(BackupError.MalformedFile)
        val ciphertext = unb64(envelope.payload)?.takeIf { it.size > BackupFormat.TAG_BITS / 8 }
            ?: return fail(BackupError.MalformedFile)

        val cipher = newCipher(Cipher.DECRYPT_MODE, password, salt, envelope.kdf.iterations, iv)
        cipher.updateAAD(envelope.associatedData())
        return try {
            DomainResult.Success(cipher.doFinal(ciphertext))
        } catch (_: BadPaddingException) { // AEADBadTagException is a subclass
            fail(BackupError.WrongPasswordOrCorrupted)
        }
    }

    private fun newCipher(mode: Int, password: CharArray, salt: ByteArray, iterations: Int, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, iterations, BackupFormat.KEY_BITS)
        val keyBytes = try {
            SecretKeyFactory.getInstance(BackupFormat.KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        try {
            return Cipher.getInstance(BackupFormat.CIPHER_ALGORITHM).apply {
                init(mode, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(BackupFormat.TAG_BITS, iv))
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun fail(error: BackupError) = DomainResult.Failure(error)

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun unb64(text: String): ByteArray? = try {
        Base64.getDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** Canonical header bytes authenticated by GCM. Order and separators are part of format v1. */
internal fun BackupEnvelope.associatedData(): ByteArray = listOf(
    format, version, createdAt,
    kdf.algorithm, kdf.iterations, kdf.salt, kdf.keyLengthBits,
    cipher.algorithm, cipher.iv, cipher.tagLengthBits,
).joinToString(separator = "|").toByteArray(Charsets.UTF_8)
