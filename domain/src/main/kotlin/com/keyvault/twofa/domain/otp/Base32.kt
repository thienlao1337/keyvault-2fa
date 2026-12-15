package com.keyvault.twofa.domain.otp

import com.keyvault.twofa.domain.result.DomainResult

sealed interface Base32Error {
    /** Nothing but separators. */
    data object Empty : Base32Error

    /** A character outside the RFC 4648 alphabet, or data after padding. [index] is in the original input. */
    data class InvalidChar(val char: Char, val index: Int) : Base32Error

    /** A data length that no Base32 encoding can produce (1, 3 or 6 chars in the last quantum). */
    data object InvalidLength : Base32Error

    /** Padding is present but the wrong amount for the data length. */
    data object InvalidPadding : Base32Error

    /** Decoded secret shorter than [minBytes]. */
    data class TooShort(val minBytes: Int, val actualBytes: Int) : Base32Error
}

/**
 * RFC 4648 §6 Base32 (standard alphabet).
 *
 * Decoding accepts what users and QR generators really produce: lowercase letters, spaces/tabs/newlines and
 * hyphens as visual separators, and omitted padding. It rejects foreign characters, data after `=`,
 * impossible lengths, and padding of the wrong size. Unused trailing bits in the final character are
 * ignored, for compatibility with existing authenticators.
 */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** RFC 4226 R6 asks for >= 128 bits; 80 bits is the de-facto minimum used by many issuers. */
    const val MIN_SECRET_BYTES = 10

    private val DECODE_TABLE = IntArray(128) { -1 }.also { table ->
        ALPHABET.forEachIndexed { value, char ->
            table[char.code] = value
            table[char.lowercaseChar().code] = value
        }
    }

    /** Required `=` count for a given (data length mod 8); -1 = impossible length. */
    private val EXPECTED_PADDING = intArrayOf(0, -1, 6, -1, 4, 3, -1, 1)

    fun decode(input: String): DomainResult<ByteArray, Base32Error> {
        val values = IntArray(input.length)
        var count = 0
        var padding = 0
        input.forEachIndexed { index, char ->
            when {
                char.isSeparator() -> Unit
                char == '=' -> padding++
                padding > 0 -> return DomainResult.Failure(Base32Error.InvalidChar(char, index))
                else -> {
                    val value = if (char.code < DECODE_TABLE.size) DECODE_TABLE[char.code] else -1
                    if (value < 0) return DomainResult.Failure(Base32Error.InvalidChar(char, index))
                    values[count++] = value
                }
            }
        }
        if (count == 0) {
            return DomainResult.Failure(if (padding > 0) Base32Error.InvalidPadding else Base32Error.Empty)
        }
        val expectedPadding = EXPECTED_PADDING[count % 8]
        if (expectedPadding < 0) return DomainResult.Failure(Base32Error.InvalidLength)
        if (padding > 0 && padding != expectedPadding) return DomainResult.Failure(Base32Error.InvalidPadding)

        val out = ByteArray(count * 5 / 8)
        var buffer = 0
        var bits = 0
        var o = 0
        for (i in 0 until count) {
            buffer = (buffer shl 5) or values[i]
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out[o++] = (buffer shr bits).toByte()
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        values.fill(0)
        return DomainResult.Success(out)
    }

    /** [decode] plus the minimum-length check used for OTP secrets. */
    fun decodeSecret(input: String): DomainResult<ByteArray, Base32Error> =
        when (val result = decode(input)) {
            is DomainResult.Failure -> result
            is DomainResult.Success ->
                if (result.value.size < MIN_SECRET_BYTES) {
                    DomainResult.Failure(Base32Error.TooShort(MIN_SECRET_BYTES, result.value.size))
                } else {
                    result
                }
        }

    fun encode(bytes: ByteArray, withPadding: Boolean = false): String {
        val sb = StringBuilder((bytes.size * 8 + 4) / 5 + 7)
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                sb.append(ALPHABET[(buffer shr bits) and 0x1F])
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        if (withPadding) while (sb.length % 8 != 0) sb.append('=')
        return sb.toString()
    }

    private fun Char.isSeparator(): Boolean = this == ' ' || this == '\t' || this == '\n' || this == '\r' || this == '-'
}
