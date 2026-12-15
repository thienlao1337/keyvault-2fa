package com.keyvault.twofa.domain.model

import java.security.MessageDigest

/**
 * Raw (decoded) shared secret.
 *
 * - Defensive copies in and out, so callers cannot mutate the internal buffer.
 * - Content equality is constant-time.
 * - [toString] never reveals key material (safe in logs and data-class toString).
 */
class Secret(bytes: ByteArray) {
    private val bytes: ByteArray = bytes.copyOf()

    init {
        require(bytes.isNotEmpty()) { "Secret must not be empty" }
    }

    val size: Int get() = bytes.size

    fun copyBytes(): ByteArray = bytes.copyOf()

    /** Runs [block] with a temporary copy that is zeroed afterwards. */
    inline fun <T> withBytes(block: (ByteArray) -> T): T {
        val copy = copyBytes()
        try {
            return block(copy)
        } finally {
            copy.fill(0)
        }
    }

    /** Zeroes the backing buffer. The instance must not be used afterwards. */
    fun wipe() = bytes.fill(0)

    override fun equals(other: Any?): Boolean =
        other is Secret && MessageDigest.isEqual(bytes, other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    override fun toString(): String = "Secret(██)"
}
