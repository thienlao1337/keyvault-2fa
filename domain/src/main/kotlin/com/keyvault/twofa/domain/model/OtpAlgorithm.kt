package com.keyvault.twofa.domain.model

import java.util.Locale

/** HMAC algorithms allowed by RFC 6238. [macName] is the JCA name for `javax.crypto.Mac`. */
enum class OtpAlgorithm(val macName: String) {
    SHA1("HmacSHA1"),
    SHA256("HmacSHA256"),
    SHA512("HmacSHA512");

    companion object {
        /** Lenient lookup: case-insensitive and tolerant of "SHA-256" style names. */
        fun fromNameOrNull(raw: String): OtpAlgorithm? {
            val normalized = raw.trim().uppercase(Locale.ROOT).replace("-", "")
            return entries.firstOrNull { it.name == normalized }
        }
    }
}
