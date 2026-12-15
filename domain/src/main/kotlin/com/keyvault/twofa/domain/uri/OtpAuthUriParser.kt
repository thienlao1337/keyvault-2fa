package com.keyvault.twofa.domain.uri

import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.Base32
import com.keyvault.twofa.domain.result.DomainResult
import com.keyvault.twofa.domain.validation.AccountValidator
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 * Parser for the Key URI Format: `otpauth://totp/[Issuer:]Account?secret=…&issuer=…&algorithm=…&digits=…&period=…`.
 *
 * Hand-written rather than `java.net.URI` because real-world QR codes often contain characters that URI
 * rejects (unencoded spaces, `@`, `+`). Rules:
 * - scheme, type and parameter names are case-insensitive;
 * - the label is percent-decoded (UTF-8); `+` in the label stays literal (e-mail addresses), `+` in the
 *   query means space (form encoding);
 * - the `issuer` parameter wins over the label prefix; either may be missing, but not both with an empty account;
 * - the first occurrence of a repeated parameter wins; unknown parameters are ignored.
 */
object OtpAuthUriParser {
    private const val SCHEME = "otpauth://"
    private const val TYPE_TOTP = "totp"

    fun parse(uri: String): DomainResult<NewAccount, OtpAuthParseError> {
        val input = uri.trim()
        if (!input.startsWith(SCHEME, ignoreCase = true)) return fail(OtpAuthParseError.NotOtpAuthUri)

        val afterScheme = input.substring(SCHEME.length).substringBefore('#')
        val slash = afterScheme.indexOf('/')
        if (slash < 0) return fail(OtpAuthParseError.Malformed)

        val type = afterScheme.substring(0, slash).lowercase(Locale.ROOT)
        if (type != TYPE_TOTP) return fail(OtpAuthParseError.UnsupportedType(type))

        val pathAndQuery = afterScheme.substring(slash + 1)
        val label = percentDecode(pathAndQuery.substringBefore('?'), plusAsSpace = false)
            ?: return fail(OtpAuthParseError.Malformed)
        val params = parseQuery(pathAndQuery.substringAfter('?', missingDelimiterValue = ""))
            ?: return fail(OtpAuthParseError.Malformed)

        val colon = label.indexOf(':')
        val labelIssuer = if (colon >= 0) label.substring(0, colon).trim() else ""
        val accountName = (if (colon >= 0) label.substring(colon + 1) else label).trim()
        val issuer = params["issuer"]?.trim()?.takeIf { it.isNotEmpty() } ?: labelIssuer
        if (issuer.isEmpty() && accountName.isEmpty()) return fail(OtpAuthParseError.MissingLabel)
        if (issuer.length > AccountValidator.MAX_LABEL_LENGTH || accountName.length > AccountValidator.MAX_LABEL_LENGTH) {
            return fail(OtpAuthParseError.LabelTooLong)
        }

        val rawSecret = params["secret"]?.takeIf { it.isNotBlank() } ?: return fail(OtpAuthParseError.MissingSecret)
        val secretBytes = when (val decoded = Base32.decodeSecret(rawSecret)) {
            is DomainResult.Failure -> return fail(OtpAuthParseError.InvalidSecret(decoded.error))
            is DomainResult.Success -> decoded.value
        }

        val algorithm = params["algorithm"]?.let { raw ->
            OtpAlgorithm.fromNameOrNull(raw) ?: return fail(OtpAuthParseError.UnsupportedAlgorithm(raw))
        } ?: OtpAlgorithm.SHA1
        val digits = params["digits"]?.let { raw ->
            raw.trim().toIntOrNull()?.takeIf { it in OtpParams.SUPPORTED_DIGITS }
                ?: return fail(OtpAuthParseError.InvalidDigits(raw))
        } ?: OtpParams.DEFAULT_DIGITS
        val period = params["period"]?.let { raw ->
            raw.trim().toIntOrNull()?.takeIf { it in OtpParams.PERIOD_RANGE }
                ?: return fail(OtpAuthParseError.InvalidPeriod(raw))
        } ?: OtpParams.DEFAULT_PERIOD_SECONDS

        val secret = Secret(secretBytes)
        secretBytes.fill(0)
        return DomainResult.Success(
            NewAccount(
                issuer = issuer,
                accountName = accountName,
                secret = secret,
                params = OtpParams(algorithm, digits, period),
            ),
        )
    }

    private fun fail(error: OtpAuthParseError) = DomainResult.Failure(error)

    private fun parseQuery(query: String): Map<String, String>? {
        val result = LinkedHashMap<String, String>()
        if (query.isEmpty()) return result
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val key = percentDecode(pair.substringBefore('='), plusAsSpace = true)?.lowercase(Locale.ROOT) ?: return null
            val value = percentDecode(pair.substringAfter('=', missingDelimiterValue = ""), plusAsSpace = true) ?: return null
            result.putIfAbsent(key, value)
        }
        return result
    }

    /** Strict percent-decoding: malformed escapes or invalid UTF-8 return null. */
    internal fun percentDecode(text: String, plusAsSpace: Boolean): String? {
        if ('%' !in text && !(plusAsSpace && '+' in text)) return text
        val out = ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '%' -> {
                    if (i + 2 >= text.length) return null
                    val hi = Character.digit(text[i + 1], 16)
                    val lo = Character.digit(text[i + 2], 16)
                    if (hi < 0 || lo < 0) return null
                    out.write((hi shl 4) or lo)
                    i += 3
                }
                c == '+' && plusAsSpace -> {
                    out.write(' '.code)
                    i++
                }
                else -> {
                    val start = i
                    while (i < text.length && text[i] != '%' && !(plusAsSpace && text[i] == '+')) i++
                    out.write(text.substring(start, i).toByteArray(Charsets.UTF_8))
                }
            }
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(out.toByteArray())).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
