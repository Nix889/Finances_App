package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import com.squareup.moshi.JsonClass

@Entity(
    tableName = "monthly_saving_targets",
    primaryKeys = ["goalId", "monthYear"],
    indices = [Index("monthYear")]
)
@JsonClass(generateAdapter = true)
data class MonthlySavingTarget(
    val goalId: String,
    val monthYear: String,
    val targetAmount: Double
)
