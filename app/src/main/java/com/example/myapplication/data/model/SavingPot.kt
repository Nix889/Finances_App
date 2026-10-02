package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

/** A pot is either a goal with a target amount or an open-ended savings bucket. */
enum class PotKind { GOAL, OPEN }

/** How the app suggests contributions to a pot ("Save X?" prompts). Nothing happens silently. */
enum class PotRuleType {
    NONE,
    /** [SavingPot.ruleValue] percent of each income recorded. */
    INCOME_PERCENT,
    /** [SavingPot.ruleValue] percent of "available to save this month". */
    LEFTOVER_PERCENT,
    /** [SavingPot.ruleValue] currency units every month. */
    MONTHLY_FIXED
}

/**
 * A named portion of a savings wallet. Its balance is the sum of its [SavingEntry] rows, so it has a
 * real history; a wallet's reserved amount is the sum of its pots' balances. A pot lives in exactly
 * one wallet ([walletId], which must be flagged `isSavings`).
 */
@Entity(
    tableName = "saving_pots",
    indices = [Index("walletId")]
)
@JsonClass(generateAdapter = true)
data class SavingPot(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: PotKind = PotKind.GOAL,
    /** Target for [PotKind.GOAL] pots; null for open pots. */
    val targetAmount: Double? = null,
    val walletId: String,
    val iconName: String = "Savings",
    val colorHex: String = "#4CAF50",
    val ruleType: PotRuleType = PotRuleType.NONE,
    val ruleValue: Double = 0.0,
    val archived: Boolean = false,
    val sortOrder: Int = 0
)
