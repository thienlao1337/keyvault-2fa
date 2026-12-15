package com.keyvault.twofa.domain.validation

import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.Base32
import com.keyvault.twofa.domain.otp.Base32Error
import com.keyvault.twofa.domain.result.DomainResult

/** Raw manual-entry form input, exactly as typed. */
data class AccountDraft(
    val issuer: String = "",
    val accountName: String = "",
    val secret: String = "",
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = OtpParams.DEFAULT_DIGITS,
    val period: String = OtpParams.DEFAULT_PERIOD_SECONDS.toString(),
) {
    override fun toString(): String =
        "AccountDraft(issuer=$issuer, accountName=$accountName, secret=██, algorithm=$algorithm, digits=$digits, period=$period)"
}

enum class AccountField { ISSUER, ACCOUNT_NAME, SECRET, DIGITS, PERIOD }

sealed interface FieldError {
    data object Required : FieldError
    data class TooLong(val max: Int) : FieldError
    data class InvalidSecret(val reason: Base32Error) : FieldError
    data object UnsupportedDigits : FieldError
    data object NotANumber : FieldError
    data class OutOfRange(val range: IntRange) : FieldError
}

/** Validates the manual-entry form. Run on every keystroke; the UI decides which errors to show. */
object AccountValidator {
    const val MAX_LABEL_LENGTH = 128

    fun validate(draft: AccountDraft): DomainResult<NewAccount, Map<AccountField, FieldError>> {
        val errors = LinkedHashMap<AccountField, FieldError>()
        val issuer = draft.issuer.trim()
        val accountName = draft.accountName.trim()

        if (issuer.length > MAX_LABEL_LENGTH) errors[AccountField.ISSUER] = FieldError.TooLong(MAX_LABEL_LENGTH)
        when {
            accountName.isEmpty() -> errors[AccountField.ACCOUNT_NAME] = FieldError.Required
            accountName.length > MAX_LABEL_LENGTH -> errors[AccountField.ACCOUNT_NAME] = FieldError.TooLong(MAX_LABEL_LENGTH)
        }

        var secretBytes: ByteArray? = null
        if (draft.secret.isBlank()) {
            errors[AccountField.SECRET] = FieldError.Required
        } else {
            when (val decoded = Base32.decodeSecret(draft.secret)) {
                is DomainResult.Failure -> errors[AccountField.SECRET] = FieldError.InvalidSecret(decoded.error)
                is DomainResult.Success -> secretBytes = decoded.value
            }
        }

        if (draft.digits !in OtpParams.SUPPORTED_DIGITS) errors[AccountField.DIGITS] = FieldError.UnsupportedDigits

        val period = draft.period.trim().toIntOrNull()
        when {
            draft.period.isBlank() -> errors[AccountField.PERIOD] = FieldError.Required
            period == null -> errors[AccountField.PERIOD] = FieldError.NotANumber
            period !in OtpParams.PERIOD_RANGE -> errors[AccountField.PERIOD] = FieldError.OutOfRange(OtpParams.PERIOD_RANGE)
        }

        if (errors.isNotEmpty() || secretBytes == null || period == null) {
            secretBytes?.fill(0)
            return DomainResult.Failure(errors)
        }
        val secret = Secret(secretBytes)
        secretBytes.fill(0)
        return DomainResult.Success(
            NewAccount(issuer, accountName, secret, OtpParams(draft.algorithm, draft.digits, period)),
        )
    }
}
