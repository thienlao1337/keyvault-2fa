package com.keyvault.twofa.domain.backup

import kotlinx.serialization.Serializable

/** Outer, unencrypted JSON of a `.kv2fa` file. Every header field is authenticated as GCM AAD. */
@Serializable
data class BackupEnvelope(
    val format: String,
    val version: Int,
    val createdAt: Long,
    val kdf: KdfParams,
    val cipher: CipherParams,
    /** Base64(ciphertext ‖ tag). */
    val payload: String,
)

@Serializable
data class KdfParams(
    val algorithm: String,
    val iterations: Int,
    /** Base64. */
    val salt: String,
    val keyLengthBits: Int,
)

@Serializable
data class CipherParams(
    val algorithm: String,
    /** Base64. */
    val iv: String,
    val tagLengthBits: Int,
)

/** Inner JSON, only ever present in memory in plaintext. */
@Serializable
internal data class BackupPayload(
    val version: Int,
    val accounts: List<BackupAccount>,
)

@Serializable
internal data class BackupAccount(
    val issuer: String,
    val accountName: String,
    /** Base32, unpadded. */
    val secret: String,
    val algorithm: String,
    val digits: Int,
    val period: Int,
    val createdAt: Long? = null,
)
