package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import com.squareup.moshi.JsonClass

@Entity(
    tableName = "subcategory_budgets",
    primaryKeys = ["subCategoryId", "monthYear"],
    indices = [Index("monthYear")]
)
@JsonClass(generateAdapter = true)
data class SubcategoryBudget(
    val subCategoryId: String,
    val monthYear: String,
    val budgetAmount: Double,
    val percentage: Double? = null
)
