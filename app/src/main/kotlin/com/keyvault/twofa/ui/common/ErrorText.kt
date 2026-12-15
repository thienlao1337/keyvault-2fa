package com.keyvault.twofa.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.keyvault.twofa.R
import com.keyvault.twofa.domain.otp.Base32Error
import com.keyvault.twofa.domain.uri.OtpAuthParseError
import com.keyvault.twofa.domain.validation.FieldError

@Composable
fun fieldErrorText(error: FieldError): String = when (error) {
    FieldError.Required -> stringResource(R.string.field_required)
    is FieldError.TooLong -> pluralStringResource(R.plurals.field_too_long, error.max, error.max)
    is FieldError.InvalidSecret -> base32ErrorText(error.reason)
    FieldError.UnsupportedDigits -> stringResource(R.string.field_unsupported_digits)
    FieldError.NotANumber -> stringResource(R.string.field_not_a_number)
    is FieldError.OutOfRange -> stringResource(R.string.field_out_of_range, error.range.first, error.range.last)
}

@Composable
fun base32ErrorText(error: Base32Error): String = when (error) {
    Base32Error.Empty -> stringResource(R.string.field_required)
    // Positions are shown 1-based to humans.
    is Base32Error.InvalidChar -> stringResource(R.string.field_secret_invalid_char, error.char.toString(), error.index + 1)
    Base32Error.InvalidLength -> stringResource(R.string.field_secret_invalid_length)
    Base32Error.InvalidPadding -> stringResource(R.string.field_secret_invalid_padding)
    // 8 Base32 characters encode 5 bytes.
    is Base32Error.TooShort -> {
        val minChars = (error.minBytes * 8 + 4) / 5
        pluralStringResource(R.plurals.field_secret_too_short, minChars, minChars)
    }
}

@Composable
fun parseErrorText(error: OtpAuthParseError): String = when (error) {
    OtpAuthParseError.NotOtpAuthUri -> stringResource(R.string.parse_not_otpauth)
    OtpAuthParseError.Malformed -> stringResource(R.string.parse_malformed)
    is OtpAuthParseError.UnsupportedType -> stringResource(R.string.parse_unsupported_type, error.type)
    OtpAuthParseError.MissingSecret -> stringResource(R.string.parse_missing_secret)
    is OtpAuthParseError.InvalidSecret -> stringResource(R.string.parse_invalid_secret)
    is OtpAuthParseError.UnsupportedAlgorithm -> stringResource(R.string.parse_unsupported_algorithm, error.value)
    is OtpAuthParseError.InvalidDigits -> stringResource(R.string.parse_invalid_digits, error.value)
    is OtpAuthParseError.InvalidPeriod -> stringResource(R.string.parse_invalid_period, error.value)
    OtpAuthParseError.MissingLabel -> stringResource(R.string.parse_missing_label)
    OtpAuthParseError.LabelTooLong -> stringResource(R.string.parse_label_too_long)
}
