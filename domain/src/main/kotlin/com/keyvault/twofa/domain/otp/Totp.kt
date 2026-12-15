package com.keyvault.twofa.domain.otp

import com.keyvault.twofa.domain.model.OtpCode
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret

/** RFC 6238 Time-based One-Time Password (T0 = 0, Unix epoch). */
object Totp {
    /** T = floor(unixSeconds / period), computed in millis so it is exact and safe for negative times. */
    fun counterAt(epochMillis: Long, periodSeconds: Int): Long =
        Math.floorDiv(epochMillis, periodSeconds * 1_000L)

    fun generate(secret: ByteArray, params: OtpParams, epochMillis: Long): OtpCode {
        val periodMillis = params.periodMillis
        val counter = Math.floorDiv(epochMillis, periodMillis)
        return OtpCode(
            value = Hotp.generate(secret, counter, params.digits, params.algorithm),
            counter = counter,
            periodMillis = periodMillis,
            remainingMillis = periodMillis - Math.floorMod(epochMillis, periodMillis),
        )
    }

    fun generate(secret: Secret, params: OtpParams, epochMillis: Long): OtpCode =
        secret.withBytes { generate(it, params, epochMillis) }
}
