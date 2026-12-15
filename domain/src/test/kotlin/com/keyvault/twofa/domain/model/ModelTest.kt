package com.keyvault.twofa.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ModelTest {
    @Test
    fun `Secret compares by content, copies defensively and redacts toString`() {
        val source = byteArrayOf(1, 2, 3)
        val secret = Secret(source)
        source[0] = 9
        assertEquals(Secret(byteArrayOf(1, 2, 3)), secret)
        secret.copyBytes()[1] = 9
        assertEquals(Secret(byteArrayOf(1, 2, 3)), secret)
        assertNotEquals(Secret(byteArrayOf(1, 2, 4)), secret)
        assertFalse("1" in secret.toString())
        assertThrows<IllegalArgumentException> { Secret(ByteArray(0)) }
    }

    @Test
    fun `OtpParams rejects unsupported values`() {
        assertThrows<IllegalArgumentException> { OtpParams(digits = 7) }
        assertThrows<IllegalArgumentException> { OtpParams(periodSeconds = 0) }
    }

    @Test
    fun `algorithm lookup is lenient`() {
        assertEquals(OtpAlgorithm.SHA256, OtpAlgorithm.fromNameOrNull(" sha-256 "))
        assertNull(OtpAlgorithm.fromNameOrNull("MD5"))
    }

    @Test
    fun `labels combine issuer and account`() {
        val secret = Secret(byteArrayOf(1))
        assertEquals("GitHub (alice)", NewAccount("GitHub", "alice", secret).label)
        assertEquals("alice", NewAccount("", "alice", secret).label)
        assertEquals("GitHub", NewAccount("GitHub", "", secret).label)
    }

    @Test
    fun `auto lock timeout falls back to default`() {
        assertEquals(AutoLockTimeout.MINUTES_5, AutoLockTimeout.fromNameOrDefault("MINUTES_5"))
        assertEquals(AutoLockTimeout.DEFAULT, AutoLockTimeout.fromNameOrDefault("bogus"))
        assertEquals(AutoLockTimeout.DEFAULT, AutoLockTimeout.fromNameOrDefault(null))
    }
}
