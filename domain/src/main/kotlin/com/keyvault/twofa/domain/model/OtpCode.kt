package com.keyvault.twofa.domain.model

/** A generated one-time password and its validity window. */
data class OtpCode(
    val value: String,
    val counter: Long,
    val periodMillis: Long,
    /** Time until the next code, in (0, periodMillis]. */
    val remainingMillis: Long,
) {
    val progressRemaining: Float get() = remainingMillis.toFloat() / periodMillis

    fun isExpiringSoon(thresholdMillis: Long = EXPIRY_WARNING_MILLIS): Boolean = remainingMillis <= thresholdMillis

    companion object {
        const val EXPIRY_WARNING_MILLIS = 5_000L
    }
}
