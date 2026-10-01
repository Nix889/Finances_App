package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

@Entity(
    tableName = "transactions",
    indices = [
        Index("monthYear"),
        Index("walletId"),
        Index("categoryId"),
        Index("subCategoryId"),
        Index("personId"),
        Index("savingGoalId")
    ]
)
@JsonClass(generateAdapter = true)
data class Transaction(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val note: String,
    val dateTimestamp: Long,
    val categoryId: String,
    val walletId: String,
    val type: TransactionType,
    val personId: String? = null,
    val monthYear: String = "", // For easy filtering by month
    val concept: String = "",
    val subCategoryId: String? = null,
    val savingGoalId: String? = null
)
