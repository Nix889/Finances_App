package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

/**
 * A monthly template the app *suggests* from; it never records anything by itself. Each month, on
 * [dayOfMonth] (clamped to the month's last day), the matching occurrence becomes "due" until the user
 * adds, adjusts or skips it. [type] is EXPENSE, INCOME or TRANSFER.
 */
@Entity(tableName = "recurring_rules", indices = [Index("walletId")])
@JsonClass(generateAdapter = true)
data class RecurringRule(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val type: TransactionType = TransactionType.EXPENSE,
    val amount: Double,
    val walletId: String,
    /** Destination wallet of a transfer. */
    val toWalletId: String? = null,
    val categoryId: String = "",
    val subCategoryId: String? = null,
    val concept: String = "",
    val note: String = "",
    val dayOfMonth: Int,
    /** First month the rule applies to ("yyyy-MM"). */
    val startMonth: String,
    /** Last day the rule applies to ("yyyy-MM-dd"); null = open ended. */
    val endDate: String? = null,
    val paused: Boolean = false
)

enum class OccurrenceStatus { ADDED, SKIPPED }

/**
 * What the user did with one month's occurrence of a rule. An occurrence with no row is *pending*
 * (once due); deleting the row (Undo) makes it pending again.
 */
@Entity(tableName = "recurring_occurrences", primaryKeys = ["ruleId", "monthYear"])
@JsonClass(generateAdapter = true)
data class RecurringOccurrence(
    val ruleId: String,
    val monthYear: String,
    val status: OccurrenceStatus,
    /** The transaction that was recorded for an ADDED occurrence. */
    val transactionId: String? = null
)
