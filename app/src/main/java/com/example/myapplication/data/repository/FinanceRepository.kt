package com.example.myapplication.data.repository

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.SavingGoal
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.Flow

interface FinanceRepository {
    fun getMonthlyData(monthYear: String): Flow<MonthlyData>
    fun getAllLoanTransactions(): Flow<List<Transaction>>

    /**
     * Makes sure every wallet has a [com.example.myapplication.data.model.WalletMonthlyConfig]
     * row for [monthYear], seeding new months from the previous month's derived ending balance
     * so balances carry forward instead of silently resetting to zero.
     */
    suspend fun ensureMonthSeeded(monthYear: String)

    /** Full-month replace, used only by the raw-JSON import/restore feature. */
    suspend fun saveMonthlyData(monthlyData: MonthlyData)

    fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<Transaction>>
    fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<CategoryBudget>>

    suspend fun seedInitialData(
        wallets: List<Wallet>,
        categories: List<Category>,
        persons: List<Person>,
        monthYear: String,
        initialBalances: Map<String, Double>
    )

    suspend fun addWallet(wallet: Wallet, initialBalance: Double, monthYear: String)
    suspend fun updateWallet(wallet: Wallet)
    suspend fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double)
    suspend fun getWalletTransactionCount(walletId: String): Int
    suspend fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean)

    suspend fun insertTransaction(transaction: Transaction)
    suspend fun deleteTransaction(transactionId: String)

    suspend fun addCategory(category: Category)
    suspend fun updateCategory(category: Category)
    suspend fun deleteCategory(categoryId: String)

    suspend fun addPerson(person: Person)
    suspend fun deletePerson(personId: String)

    suspend fun addSavingGoal(goal: SavingGoal)
    suspend fun updateSavingGoal(goal: SavingGoal)
    suspend fun deleteSavingGoal(goalId: String)

    suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double)
}
