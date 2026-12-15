package com.keyvault.twofa.domain.validation

import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.otp.Base32Error
import com.keyvault.twofa.domain.testutil.assertFailure
import com.keyvault.twofa.domain.testutil.assertSuccess
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class AccountValidatorTest {
    private val valid = AccountDraft(
        issuer = "  GitHub ",
        accountName = " alice ",
        secret = "jbsw y3dp ehpk 3pxp",
        algorithm = OtpAlgorithm.SHA256,
        digits = 8,
        period = "60",
    )

    @Test
    fun `valid draft becomes a trimmed NewAccount`() {
        val account = AccountValidator.validate(valid).assertSuccess()
        assertEquals("GitHub", account.issuer)
        assertEquals("alice", account.accountName)
        assertEquals(OtpParams(OtpAlgorithm.SHA256, 8, 60), account.params)
        assertEquals(10, account.secret.size)
    }

    @Test
    fun `issuer is optional`() {
        AccountValidator.validate(valid.copy(issuer = "")).assertSuccess()
    }

    @Test
    fun `empty form reports required fields`() {
        val errors = AccountValidator.validate(AccountDraft()).assertFailure()
        assertEquals(
            mapOf(AccountField.ACCOUNT_NAME to FieldError.Required, AccountField.SECRET to FieldError.Required),
            errors,
        )
    }

    @Test
    fun `every invalid field is reported at once`() {
        val errors = AccountValidator.validate(
            valid.copy(issuer = "x".repeat(129), secret = "JBSW!", digits = 7, period = "5"),
        ).assertFailure()
        assertEquals(FieldError.TooLong(128), errors[AccountField.ISSUER])
        assertEquals(FieldError.InvalidSecret(Base32Error.InvalidChar('!', 4)), errors[AccountField.SECRET])
        assertEquals(FieldError.UnsupportedDigits, errors[AccountField.DIGITS])
        assertEquals(FieldError.OutOfRange(OtpParams.PERIOD_RANGE), errors[AccountField.PERIOD])
    }

    @Test
    fun `period must be numeric`() {
        val errors = AccountValidator.validate(valid.copy(period = "3O")).assertFailure()
        assertEquals(FieldError.NotANumber, errors[AccountField.PERIOD])
    }

    @Test
    fun `short secret is reported`() {
        val errors = AccountValidator.validate(valid.copy(secret = "MZXW6YTB")).assertFailure()
        assertEquals(FieldError.InvalidSecret(Base32Error.TooShort(10, 5)), errors[AccountField.SECRET])
    }

    @Test
    fun `draft toString hides the secret`() {
        assertFalse("JBSW" in valid.toString().uppercase())
    }
}
