package com.keyvault.twofa.data.mapper

import com.keyvault.twofa.data.crypto.EncryptedPayload
import com.keyvault.twofa.data.crypto.SecretCipher
import com.keyvault.twofa.data.local.AccountEntity
import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret

/**
 * @throws java.security.GeneralSecurityException if the secret cannot be decrypted.
 * @throws IllegalArgumentException on corrupt Base64 or unsupported OTP parameters.
 */
internal fun AccountEntity.toDomain(cipher: SecretCipher): Account {
    val algorithm = requireNotNull(OtpAlgorithm.fromNameOrNull(algorithm)) { "Unknown algorithm" }
    val params = OtpParams(algorithm, digits, period)
    val bytes = cipher.decrypt(EncryptedPayload(encryptedSecret, iv))
    try {
        return Account(id, issuer, accountName, Secret(bytes), params, createdAt)
    } finally {
        bytes.fill(0)
    }
}

internal fun NewAccount.toEntity(cipher: SecretCipher, nowMillis: Long): AccountEntity {
    val payload = secret.withBytes(cipher::encrypt)
    return AccountEntity(
        issuer = issuer.trim(),
        accountName = accountName.trim(),
        encryptedSecret = payload.ciphertext,
        iv = payload.iv,
        algorithm = params.algorithm.name,
        digits = params.digits,
        period = params.periodSeconds,
        createdAt = createdAtMillis ?: nowMillis,
    )
}
