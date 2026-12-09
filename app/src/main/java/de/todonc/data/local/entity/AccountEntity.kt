package de.todonc.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val accountId: String,
    val serverUrl: String,
    val loginName: String,
    val displayName: String?,
    val secretRef: String,
)
