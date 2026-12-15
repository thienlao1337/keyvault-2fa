package com.keyvault.twofa.domain.model

/** A stored, decrypted account. */
data class Account(
    val id: Long,
    val issuer: String,
    val accountName: String,
    val secret: Secret,
    val params: OtpParams,
    val createdAtMillis: Long,
) {
    val label: String get() = displayLabel(issuer, accountName)
}

/** An account that has not been persisted yet. [createdAtMillis] is kept when restoring a backup. */
data class NewAccount(
    val issuer: String,
    val accountName: String,
    val secret: Secret,
    val params: OtpParams = OtpParams(),
    val createdAtMillis: Long? = null,
) {
    val label: String get() = displayLabel(issuer, accountName)
}

/** Current code for one account, without the secret, ready for presentation. */
data class AccountCode(
    val accountId: Long,
    val issuer: String,
    val accountName: String,
    val code: OtpCode,
) {
    val label: String get() = displayLabel(issuer, accountName)
}

internal fun displayLabel(issuer: String, accountName: String): String = when {
    issuer.isBlank() -> accountName
    accountName.isBlank() -> issuer
    else -> "$issuer ($accountName)"
}
