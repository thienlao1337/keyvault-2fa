package com.keyvault.twofa.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY issuer COLLATE NOCASE, account_name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY issuer COLLATE NOCASE, account_name COLLATE NOCASE, id")
    suspend fun getAll(): List<AccountEntity>

    @Insert
    suspend fun insert(entity: AccountEntity): Long

    /** Runs in a single transaction. */
    @Insert
    suspend fun insertAll(entities: List<AccountEntity>)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteById(id: Long)
}
