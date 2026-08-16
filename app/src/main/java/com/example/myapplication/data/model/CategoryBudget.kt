package com.example.myapplication.data.model

import androidx.room.Entity

@Entity(tableName = "category_budgets", primaryKeys = ["categoryId", "monthYear"])
data class CategoryBudget(
    val categoryId: String,
    val monthYear: String,
    val budgetAmount: Double
)
