package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

enum class EntrySource { ALLOCATION, WITHDRAWAL, GAIN, SUGGESTION, ADJUSTMENT }

/**
 * One dated change to a pot's balance: positive = money reserved for the pot, negative = released
 * or taken out. [transactionId] links the entry to the deposit/withdrawal transaction that caused
 * it, so editing or deleting that transaction keeps the pot consistent.
 */
@Entity(
    tableName = "saving_entries",
    foreignKeys = [
        ForeignKey(
            entity = SavingPot::class,
            parentColumns = ["id"],
            childColumns = ["potId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("potId"), Index("monthYear"), Index("transactionId")]
)
@JsonClass(generateAdapter = true)
data class SavingEntry(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val potId: String,
    val amount: Double,
    val timestamp: Long = System.currentTimeMillis(),
    /** "yyyy-MM" of [timestamp]; lets suggestions know what was already applied this month. */
    val monthYear: String,
    val source: EntrySource = EntrySource.ALLOCATION,
    val note: String = "",
    val transactionId: String? = null
)
