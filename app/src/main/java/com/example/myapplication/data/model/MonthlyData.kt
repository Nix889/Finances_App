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
    val subcategories: List<Subcategory> = emptyList(),
    val persons: List<Person> = emptyList(),
    val categoryBudgets: Map<String, Double> = emptyMap(), // categoryId -> budgetAmount
    val subcategoryBudgets: Map<String, Double> = emptyMap(), // subCategoryId -> budgetAmount
    val subcategoryBudgetPercentages: Map<String, Double?> = emptyMap(), // subCategoryId -> percentage
    val savingGoals: List<SavingGoal> = emptyList(),
    val monthlySavingTargets: Map<String, Double> = emptyMap(), // goalId -> targetAmount
    val savingCategories: List<SavingCategory> = emptyList(),
    val savingCategoryBudgets: Map<String, Double> = emptyMap(), // savingCategoryId -> budgetAmount
    val savingCategoryBudgetPercentages: Map<String, Double?> = emptyMap() // savingCategoryId -> percentage
) {
    fun getTotalLiquidBalance(): Double {
        return wallets.sumOf { getWalletBalance(it.id) }.round()
    }

    /**
     * General Savings Credit Pool = max(0.0, Total Liquid Balance - Total Expense Budget)
     */
    fun getAvailableSavingsPool(): Double {
        return maxOf(0.0, getTotalLiquidBalance() - getTotalExpenseBudget()).round()
    }

    /**
     * Deficit Amount = max(0.0, Total Expense Budget - Total Liquid Balance)
     */
    fun getDeficitAmount(): Double {
        return maxOf(0.0, getTotalExpenseBudget() - getTotalLiquidBalance()).round()
    }

    /**
     * Saving Category Budget = computed share of the Available Savings Pool.
     */
    fun getSavingCategoryBudget(savingCategoryId: String): Double {
        val explicitAmount = savingCategoryBudgets[savingCategoryId] ?: 0.0
        val percentage = savingCategoryBudgetPercentages[savingCategoryId]
        val pool = getAvailableSavingsPool()
        if (percentage != null && percentage > 0.0) {
            return (pool * (percentage / 100.0)).round()
        }
        if (explicitAmount > 0.0) {
            return explicitAmount.round()
        }
        return 0.0
    }
    /** Balance of every wallet, computed in one pass over the month's transactions (cached per instance). */
    @delegate:Transient
    private val walletBalances: Map<String, Double> by lazy {
        val balances = HashMap<String, Double>()
        walletConfigs.forEach { balances[it.walletId] = it.initialBalance }
        transactions.forEach { tx ->
            when (tx.type) {
                TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT ->
                    balances[tx.walletId] = (balances[tx.walletId] ?: 0.0) + tx.amount
                TransactionType.EXPENSE, TransactionType.LOAN_GIVEN ->
                    balances[tx.walletId] = (balances[tx.walletId] ?: 0.0) - tx.amount
                TransactionType.TRANSFER -> {
                    balances[tx.walletId] = (balances[tx.walletId] ?: 0.0) - tx.amount
                    if (tx.categoryId.isNotBlank()) {
                        balances[tx.categoryId] = (balances[tx.categoryId] ?: 0.0) + tx.amount
                    }
                }
            }
        }
        balances.mapValues { it.value.round() }
    }

    fun getWalletBalance(walletId: String): Double = walletBalances[walletId] ?: 0.0

    /**
     * Category Total Budget = Sum of all subcategory budgets under this category (including General).
     */
    fun getCategoryTotalBudget(categoryId: String): Double {
        val catSubs = subcategories.filter { it.categoryId == categoryId }
        val sumSubs = catSubs.sumOf { subcategoryBudgets[it.id] ?: 0.0 }
        if (sumSubs > 0) return sumSubs.round()
        return (categoryBudgets[categoryId] ?: 0.0).round()
    }

    /**
     * Total Expense Budget = Sum of all expense category total budgets.
     */
    fun getTotalExpenseBudget(): Double {
        return categories
            .filter { it.type == TransactionType.EXPENSE }
            .sumOf { getCategoryTotalBudget(it.id) }
            .round()
    }

    /**
     * Total Savings Target = Sum of all monthly saving targets for active saving goals.
     */
    fun getTotalSavingsBudget(): Double {
        if (monthlySavingTargets.isNotEmpty()) {
            return monthlySavingTargets.values.sum().round()
        }
        return savingGoals.sumOf { it.targetAmount }.round()
    }

    /**
     * Global Monthly Budget = Total Expense Budget + Total Savings Target.
     */
    fun getGlobalMonthlyBudget(): Double {
        return (getTotalExpenseBudget() + getTotalSavingsBudget()).round()
    }

    /**
     * Total actual expenses spent for a given category in this month.
     */
    fun getCategorySpent(categoryId: String): Double {
        return transactions
            .filter { it.categoryId == categoryId && it.type == TransactionType.EXPENSE }
            .sumOf { it.amount }
            .round()
    }

    /**
     * Total actual savings deposited/credited towards a saving goal in this month.
     */
    fun getSavingGoalMonthlySaved(goalId: String): Double {
        return transactions
            .filter { it.savingGoalId == goalId }
            .sumOf { it.savingContribution() }
            .round()
    }
}

/**
 * Signed amount a transaction contributes to its saving goal: money put aside (expense/transfer)
 * counts up, a withdrawal recorded as income counts down.
 */
fun Transaction.savingContribution(): Double = when (type) {
    TransactionType.INCOME -> -amount
    else -> amount
}

/** goalId -> all-time net contribution from linked transactions. */
fun List<Transaction>.savedPerGoal(): Map<String, Double> =
    filter { it.savingGoalId != null }
        .groupBy { it.savingGoalId!! }
        .mapValues { (_, txs) -> txs.sumOf { it.savingContribution() }.round() }
