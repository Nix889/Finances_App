package com.example.myapplication.data.model

import androidx.room.ColumnInfo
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
        Index("savingGoalId"),
        Index("toWalletId"),
        Index("dateTimestamp")
    ]
)
@JsonClass(generateAdapter = true)
data class Transaction(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val amount: Double,
    val note: String,
    val dateTimestamp: Long,
    /** The category; empty for transfers and loans (a transfer's destination is [toWalletId]). */
    val categoryId: String,
    val walletId: String,
    val type: TransactionType,
    val personId: String? = null,
    val monthYear: String = "", // For easy filtering by month
    val concept: String = "",
    val subCategoryId: String? = null,
    /**
     * Saving pot this transaction deposits into / withdraws from, [com.example.myapplication.data.savings.SPLIT_ACROSS_POTS],
     * or null. The column keeps its historical name `savingGoalId` (SQLite cannot drop/rename columns on minSdk 26).
     */
    @ColumnInfo(name = "savingGoalId")
    val savingPotId: String? = null,
    /** Destination wallet of a TRANSFER (`walletId` is the source); null for every other type. */
    val toWalletId: String? = null
)
