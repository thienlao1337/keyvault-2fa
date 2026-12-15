package com.keyvault.twofa.data

import app.cash.turbine.test
import com.keyvault.twofa.data.crypto.EncryptedPayload
import com.keyvault.twofa.data.crypto.SecretCipher
import com.keyvault.twofa.data.local.AccountDao
import com.keyvault.twofa.data.local.AccountEntity
import com.keyvault.twofa.data.repository.AccountRepositoryImpl
import com.keyvault.twofa.domain.model.NewAccount
import com.keyvault.twofa.domain.model.OtpAlgorithm
import com.keyvault.twofa.domain.model.OtpParams
import com.keyvault.twofa.domain.model.Secret
import com.keyvault.twofa.domain.otp.EpochClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AccountRepositoryImplTest {

    /** Same AES-GCM scheme as KeystoreCryptoManager, with a software key (the Keystore needs a device). */
    private class SoftwareGcmCipher(private val key: SecretKey = newKey()) : SecretCipher {
        override fun encrypt(plaintext: ByteArray): EncryptedPayload {
            val iv = ByteArray(12).also(SecureRandom()::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            return EncryptedPayload(b64(cipher.doFinal(plaintext)), b64(iv))
        }

        override fun decrypt(payload: EncryptedPayload): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.getDecoder().decode(payload.iv)))
            return cipher.doFinal(Base64.getDecoder().decode(payload.ciphertext))
        }

        companion object {
            fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        }
    }

    private class FakeDao : AccountDao {
        val rows = MutableStateFlow<List<AccountEntity>>(emptyList())
        private var nextId = 1L
        override fun observeAll(): Flow<List<AccountEntity>> = rows
        override suspend fun getAll() = rows.value
        override suspend fun insert(entity: AccountEntity): Long {
            val id = nextId++
            rows.update { it + entity.copy(id = id) }
            return id
        }
        override suspend fun insertAll(entities: List<AccountEntity>) = entities.forEach { insert(it) }
        override suspend fun deleteById(id: Long) = rows.update { list -> list.filterNot { it.id == id } }
    }

    private val secretBytes = "12345678901234567890".toByteArray()
    private val account = NewAccount(" GitHub ", " alice ", Secret(secretBytes), OtpParams(OtpAlgorithm.SHA256, 8, 60))

    private fun TestScope.repository(dao: AccountDao, cipher: SecretCipher = SoftwareGcmCipher()) =
        AccountRepositoryImpl(dao, cipher, EpochClock { 1_000L }, StandardTestDispatcher(testScheduler))

    @Test
    fun `secret is stored encrypted with its own IV, never in plaintext`() = runTest {
        val dao = FakeDao()
        val repo = repository(dao)
        repo.add(account)
        repo.add(account.copy(accountName = "bob"))

        val (first, second) = dao.rows.value
        val plaintextB64 = Base64.getEncoder().encodeToString(secretBytes)
        listOf(first, second).forEach { row ->
            assertFalse(row.encryptedSecret.contains(plaintextB64))
            assertEquals(12, Base64.getDecoder().decode(row.iv).size)
            assertFalse(row.toString().contains(row.encryptedSecret))
        }
        assertNotEquals(first.iv, second.iv)
        assertNotEquals(first.encryptedSecret, second.encryptedSecret)
    }

    @Test
    fun `round trip restores the account, trims labels and sets createdAt`() = runTest {
        val repo = repository(FakeDao())
        val id = repo.add(account)

        val stored = repo.getAll().single()
        assertEquals(id, stored.id)
        assertEquals("GitHub", stored.issuer)
        assertEquals("alice", stored.accountName)
        assertEquals(Secret(secretBytes), stored.secret)
        assertEquals(OtpParams(OtpAlgorithm.SHA256, 8, 60), stored.params)
        assertEquals(1_000L, stored.createdAtMillis)
    }

    @Test
    fun `createdAt from a backup is preserved`() = runTest {
        val repo = repository(FakeDao())
        repo.addAll(listOf(account.copy(createdAtMillis = 42L)))
        assertEquals(42L, repo.getAll().single().createdAtMillis)
    }

    @Test
    fun `observe emits decrypted accounts and follows deletes`() = runTest {
        val repo = repository(FakeDao())
        repo.observeAccounts().test {
            assertEquals(emptyList<Any>(), awaitItem())
            val id = repo.add(account)
            assertEquals(listOf(id), awaitItem().map { it.id })
            repo.delete(id)
            assertEquals(emptyList<Any>(), awaitItem())
        }
    }

    @Test
    fun `rows that cannot be decrypted are skipped instead of failing the vault`() = runTest {
        val dao = FakeDao()
        repository(dao, SoftwareGcmCipher()).add(account) // written with another key
        val repo = repository(dao, SoftwareGcmCipher())
        repo.add(account.copy(accountName = "readable"))

        assertEquals(listOf("readable"), repo.getAll().map { it.accountName })
    }

    @Test
    fun `rows with corrupt parameters are skipped`() = runTest {
        val dao = FakeDao()
        val repo = repository(dao)
        repo.add(account)
        dao.rows.update { rows -> rows.map { it.copy(digits = 7) } }
        assertEquals(emptyList<Any>(), repo.getAll())
    }
}
