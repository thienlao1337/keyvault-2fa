package com.keyvault.twofa.domain.backup

/** Constants of the `.kv2fa` v1 format. Changing any of them requires a new [VERSION]. */
object BackupFormat {
    const val FORMAT = "kv2fa"
    const val VERSION = 1
    const val FILE_EXTENSION = "kv2fa"
    const val MIME_TYPE = "application/octet-stream"

    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val CIPHER_ALGORITHM = "AES/GCM/NoPadding"
    const val DEFAULT_ITERATIONS = 600_000 // OWASP 2023 recommendation for PBKDF2-HMAC-SHA256
    val ITERATION_RANGE: IntRange = 100_000..10_000_000 // guards against downgraded or DoS-sized files
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val KEY_BITS = 256
    const val TAG_BITS = 128

    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_FILE_CHARS = 5 * 1024 * 1024
}
