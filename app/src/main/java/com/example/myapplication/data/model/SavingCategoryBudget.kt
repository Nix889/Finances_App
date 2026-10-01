package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import com.squareup.moshi.JsonClass

@Entity(
    tableName = "saving_category_budgets",
    primaryKeys = ["savingCategoryId", "monthYear"],
    indices = [Index("monthYear")]
)
@JsonClass(generateAdapter = true)
data class SavingCategoryBudget(
    val savingCategoryId: String,
    val monthYear: String,
    val budgetAmount: Double,
    val percentage: Double? = null
)
