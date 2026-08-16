package com.example.myapplication.data.model

import androidx.room.Entity
import com.squareup.moshi.JsonClass

@Entity(
    tableName = "wallet_monthly_configs",
    primaryKeys = ["walletId", "monthYear"]
)
@JsonClass(generateAdapter = true)
data class WalletMonthlyConfig(
    val walletId: String,
    val monthYear: String, // Format: YYYY-MM
    val initialBalance: Double
)
