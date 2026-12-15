package com.keyvault.twofa.domain.usecase

import com.keyvault.twofa.domain.model.Account
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.Secret
import java.util.Locale

/**
 * Two entries are duplicates when issuer and account name match (trimmed, case-insensitive)
 * AND the secrets are identical. Same label with a different secret is a re-enrolment, not a duplicate.
 */
internal fun isDuplicate(issuerA: String, nameA: String, secretA: Secret, issuerB: String, nameB: String, secretB: Secret) =
    issuerA.normalized() == issuerB.normalized() && nameA.normalized() == nameB.normalized() && secretA == secretB

internal fun Account.isDuplicateOf(other: NewAccount) =
    isDuplicate(issuer, accountName, secret, other.issuer, other.accountName, other.secret)

internal fun NewAccount.isDuplicateOf(other: NewAccount) =
    isDuplicate(issuer, accountName, secret, other.issuer, other.accountName, other.secret)

private fun String.normalized() = trim().lowercase(Locale.ROOT)
