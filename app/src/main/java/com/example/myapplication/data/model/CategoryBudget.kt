package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Index
import com.squareup.moshi.JsonClass

@Entity(
    tableName = "category_budgets",
    primaryKeys = ["categoryId", "monthYear"],
    indices = [Index("monthYear")]
)
@JsonClass(generateAdapter = true)
data class CategoryBudget(
    val categoryId: String,
    val monthYear: String,
    val budgetAmount: Double
)
