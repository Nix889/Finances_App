package com.example.myapplication.data.model

import com.example.myapplication.util.round
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class MonthlyData(
    val monthYear: String, // Format: YYYY-MM
    val wallets: List<Wallet> = emptyList(),
    val walletConfigs: List<WalletMonthlyConfig> = emptyList(),
    val transactions: List<Transaction> = emptyList(),
    val categories: List<Category> = emptyList(),
    val persons: List<Person> = emptyList(),
    val categoryBudgets: Map<String, Double> = emptyMap(), // categoryId -> budgetAmount
    val savingGoals: List<SavingGoal> = emptyList()
) {
    fun getWalletBalance(walletId: String): Double {
        val initial = walletConfigs.find { it.walletId == walletId }?.initialBalance ?: 0.0
        val walletTransactions = transactions.filter { it.walletId == walletId || (it.type == TransactionType.TRANSFER && it.categoryId == walletId) }
        
        var current = initial
        walletTransactions.forEach { tx ->
            when (tx.type) {
                TransactionType.INCOME, TransactionType.LOAN_TAKEN -> current += tx.amount
                TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> current -= tx.amount
                TransactionType.TRANSFER -> {
                    if (tx.walletId == walletId) current -= tx.amount
                    if (tx.categoryId == walletId) current += tx.amount
                }
            }
        }
        return current.round()
    }
}
