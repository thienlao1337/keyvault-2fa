package com.keyvault.twofa.domain.uri

import com.keyvault.twofa.domain.otp.Base32Error

sealed interface OtpAuthParseError {
    data object NotOtpAuthUri : OtpAuthParseError
    data object Malformed : OtpAuthParseError
    data class UnsupportedType(val type: String) : OtpAuthParseError
    data object MissingSecret : OtpAuthParseError
    data class InvalidSecret(val reason: Base32Error) : OtpAuthParseError
    data class UnsupportedAlgorithm(val value: String) : OtpAuthParseError
    data class InvalidDigits(val value: String) : OtpAuthParseError
    data class InvalidPeriod(val value: String) : OtpAuthParseError
    data object MissingLabel : OtpAuthParseError
    data object LabelTooLong : OtpAuthParseError
}
