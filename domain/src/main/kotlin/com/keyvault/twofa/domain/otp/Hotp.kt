package com.keyvault.twofa.domain.otp

import com.keyvault.twofa.domain.model.OtpAlgorithm
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** RFC 4226 HMAC-based One-Time Password. */
object Hotp {
    const val MAX_DIGITS = 9 // 10^9 still fits in a 31-bit truncated value

    private val POWERS_OF_TEN = IntArray(MAX_DIGITS + 1).also { p ->
        p[0] = 1
        for (i in 1..MAX_DIGITS) p[i] = p[i - 1] * 10
    }

    fun generate(
        secret: ByteArray,
        counter: Long,
        digits: Int,
        algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    ): String {
        require(secret.isNotEmpty()) { "Secret must not be empty" }
        require(digits in 1..MAX_DIGITS) { "digits must be in 1..$MAX_DIGITS" }

        val mac = Mac.getInstance(algorithm.macName)
        mac.init(SecretKeySpec(secret, algorithm.macName))
        val hash = mac.doFinal(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(counter).array())

        val code = dynamicTruncate(hash) % POWERS_OF_TEN[digits]
        return code.toString().padStart(digits, '0')
    }

    /** RFC 4226 §5.3: 31-bit value at the offset given by the low nibble of the last byte. */
    internal fun dynamicTruncate(hash: ByteArray): Int {
        val offset = hash[hash.size - 1].toInt() and 0x0F
        return ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
    }
}
