package com.keyvault.twofa.data.crypto

/** Base64-encoded AES-GCM output as stored in [com.keyvault.twofa.data.local.AccountEntity]. */
data class EncryptedPayload(val ciphertext: String, val iv: String)

/** At-rest encryption of individual secrets. Abstracted so the repository is testable on the JVM. */
interface SecretCipher {
    /** @throws java.security.GeneralSecurityException */
    fun encrypt(plaintext: ByteArray): EncryptedPayload

    /** @throws java.security.GeneralSecurityException on a wrong key or tampered data. */
    fun decrypt(payload: EncryptedPayload): ByteArray
}
