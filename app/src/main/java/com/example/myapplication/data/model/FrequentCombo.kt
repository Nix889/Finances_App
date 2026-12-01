package com.example.myapplication.data.model

/** A way the user often records transactions: the same type, category, subcategory and wallet, used [uses] times. */
data class FrequentCombo(
    val type: TransactionType,
    val categoryId: String,
    val subCategoryId: String?,
    val walletId: String,
    val uses: Int
)
