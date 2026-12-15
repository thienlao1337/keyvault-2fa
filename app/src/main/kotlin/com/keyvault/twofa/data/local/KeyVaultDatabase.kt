package com.keyvault.twofa.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [AccountEntity::class], version = 1, exportSchema = true)
abstract class KeyVaultDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao

    companion object {
        const val NAME = "keyvault.db"
    }
}
