package com.keyvault.twofa.domain.model

/** TOTP generation parameters. Construction fails fast on values the app does not support. */
data class OtpParams(
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = DEFAULT_DIGITS,
    val periodSeconds: Int = DEFAULT_PERIOD_SECONDS,
) {
    init {
        require(digits in SUPPORTED_DIGITS) { "Unsupported digits: $digits" }
        require(periodSeconds in PERIOD_RANGE) { "Period out of range: $periodSeconds" }
    }

    val periodMillis: Long get() = periodSeconds * 1_000L

    companion object {
        const val DEFAULT_DIGITS = 6
        const val DEFAULT_PERIOD_SECONDS = 30
        val SUPPORTED_DIGITS: Set<Int> = setOf(6, 8)
        val PERIOD_RANGE: IntRange = 10..300
    }
}
