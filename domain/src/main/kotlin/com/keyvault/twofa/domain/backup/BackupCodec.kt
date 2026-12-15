package com.keyvault.twofa.domain.backup

import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.Base32
import com.keyvault.twofa.domain.result.DomainResult
import com.keyvault.twofa.domain.result.flatMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Accounts ⇄ `.kv2fa` file content (UTF-8 JSON text). */
class BackupCodec(private val crypto: BackupCrypto = BackupCrypto()) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** The caller owns [password] and should wipe it afterwards. */
    fun encode(accounts: List<Account>, password: CharArray, nowMillis: Long): String {
        require(password.size >= BackupFormat.MIN_PASSWORD_LENGTH) { "Password too short" }
        val payload = BackupPayload(BackupFormat.VERSION, accounts.map { it.toBackupAccount() })
        val plaintext = json.encodeToString(BackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8)
        try {
            return json.encodeToString(BackupEnvelope.serializer(), crypto.encrypt(plaintext, password, nowMillis))
        } finally {
            plaintext.fill(0)
        }
    }

    /** The caller owns [password] and should wipe it afterwards. */
    fun decode(content: String, password: CharArray): DomainResult<List<NewAccount>, BackupError> {
        if (content.length > BackupFormat.MAX_FILE_CHARS) return DomainResult.Failure(BackupError.FileTooLarge)
        return parseEnvelope(content)
            .flatMap { envelope -> crypto.decrypt(envelope, password) }
            .flatMap { plaintext ->
                try {
                    parsePayload(plaintext)
                } finally {
                    plaintext.fill(0)
                }
            }
    }

    /** Checks format and version before full decoding, so a future v2 is reported as such, not as "malformed". */
    private fun parseEnvelope(content: String): DomainResult<BackupEnvelope, BackupError> = try {
        val root = json.parseToJsonElement(content) as? JsonObject
            ?: return DomainResult.Failure(BackupError.MalformedFile)
        val format = root["format"]?.jsonPrimitive?.contentOrNull
        val version = root["version"]?.jsonPrimitive?.intOrNull
        when {
            format != BackupFormat.FORMAT -> DomainResult.Failure(BackupError.UnsupportedFormat)
            version != BackupFormat.VERSION -> DomainResult.Failure(BackupError.UnsupportedVersion(version))
            else -> DomainResult.Success(json.decodeFromJsonElement(BackupEnvelope.serializer(), root))
        }
    } catch (_: IllegalArgumentException) { // includes SerializationException
        DomainResult.Failure(BackupError.MalformedFile)
    }

    private fun parsePayload(plaintext: ByteArray): DomainResult<List<NewAccount>, BackupError> {
        val payload = try {
            json.decodeFromString(BackupPayload.serializer(), String(plaintext, Charsets.UTF_8))
        } catch (_: IllegalArgumentException) {
            return DomainResult.Failure(BackupError.MalformedFile)
        }
        if (payload.version != BackupFormat.VERSION) {
            return DomainResult.Failure(BackupError.UnsupportedVersion(payload.version))
        }
        val accounts = payload.accounts.mapIndexed { index, entry ->
            entry.toNewAccount() ?: return DomainResult.Failure(BackupError.InvalidEntry(index))
        }
        return DomainResult.Success(accounts)
    }

    private fun Account.toBackupAccount() = BackupAccount(
        issuer = issuer,
        accountName = accountName,
        secret = secret.withBytes { Base32.encode(it) },
        algorithm = params.algorithm.name,
        digits = params.digits,
        period = params.periodSeconds,
        createdAt = createdAtMillis,
    )

    private fun BackupAccount.toNewAccount(): NewAccount? {
        val algorithm = OtpAlgorithm.fromNameOrNull(algorithm) ?: return null
        if (digits !in OtpParams.SUPPORTED_DIGITS || period !in OtpParams.PERIOD_RANGE) return null
        if (issuer.isBlank() && accountName.isBlank()) return null
        val bytes = Base32.decodeSecret(secret).let { it as? DomainResult.Success }?.value ?: return null
        val secret = Secret(bytes)
        bytes.fill(0)
        return NewAccount(issuer.trim(), accountName.trim(), secret, OtpParams(algorithm, digits, period), createdAt)
    }
}
