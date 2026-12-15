package com.keyvault.twofa.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One TOTP account. Only the secret is encrypted; labels are needed for sorting and search. */
@Entity(
    tableName = "accounts",
    indices = [Index("issuer"), Index("account_name")],
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "issuer") val issuer: String,
    @ColumnInfo(name = "account_name") val accountName: String,
    /** Base64(ciphertext ‖ 128-bit GCM tag) produced by the Android Keystore key. */
    @ColumnInfo(name = "encrypted_secret") val encryptedSecret: String,
    /** Base64 of the 12-byte IV the Keystore generated for this record. */
    @ColumnInfo(name = "iv") val iv: String,
    /** "SHA1" | "SHA256" | "SHA512" */
    @ColumnInfo(name = "algorithm") val algorithm: String,
    @ColumnInfo(name = "digits") val digits: Int,
    @ColumnInfo(name = "period") val period: Int = 30,
    /** Epoch millis. */
    @ColumnInfo(name = "created_at") val createdAt: Long,
) {
    override fun toString(): String = "AccountEntity(id=$id, issuer=$issuer, accountName=$accountName)"
}
