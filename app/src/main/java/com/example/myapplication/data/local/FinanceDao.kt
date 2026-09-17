package com.example.myapplication.data.local

import androidx.room.*
import com.example.myapplication.data.model.*
import com.example.myapplication.data.model.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    // Wallets
    @Query("SELECT * FROM wallets")
    fun getAllWallets(): Flow<List<Wallet>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWallet(wallet: Wallet)

    @Query("SELECT * FROM wallet_monthly_configs WHERE monthYear = :monthYear")
    fun getWalletConfigsByMonth(monthYear: String): Flow<List<WalletMonthlyConfig>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWalletConfig(config: WalletMonthlyConfig)

    @Update
    suspend fun updateWalletConfig(config: WalletMonthlyConfig)

    @Query("SELECT * FROM wallets WHERE id = :id")
    suspend fun getWalletById(id: String): Wallet?

    @Query("DELETE FROM wallets WHERE id = :id")
    suspend fun deleteWalletById(id: String)

    @Update
    suspend fun updateWallet(wallet: Wallet)

    @Delete
    suspend fun deleteWallet(wallet: Wallet)

    @Query("SELECT COUNT(*) FROM transactions WHERE walletId = :walletId OR (type = 'TRANSFER' AND categoryId = :walletId)")
    suspend fun countTransactionsForWallet(walletId: String): Int

    @Query("DELETE FROM transactions WHERE walletId = :walletId OR (type = 'TRANSFER' AND categoryId = :walletId)")
    suspend fun deleteTransactionsForWallet(walletId: String)

    @Query("DELETE FROM wallet_monthly_configs WHERE walletId = :walletId")
    suspend fun deleteWalletConfigsForWallet(walletId: String)

    // Transactions
    @Query("SELECT * FROM transactions WHERE monthYear = :monthYear")
    fun getTransactionsByMonth(monthYear: String): Flow<List<com.example.myapplication.data.model.Transaction>>

    @Query("SELECT * FROM transactions WHERE type IN ('LOAN_GIVEN', 'LOAN_TAKEN')")
    fun getAllLoanTransactions(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear")
    fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<com.example.myapplication.data.model.Transaction>>

    @Query("SELECT * FROM transactions WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear AND (walletId = :walletId OR (type = 'TRANSFER' AND categoryId = :walletId))")
    suspend fun getWalletTransactionsForRange(walletId: String, startMonthYear: String, endMonthYear: String): List<com.example.myapplication.data.model.Transaction>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: com.example.myapplication.data.model.Transaction)

    @Update
    suspend fun updateTransaction(transaction: com.example.myapplication.data.model.Transaction)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getTransactionById(id: String): Transaction?

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: String)

    @Query("DELETE FROM transactions WHERE monthYear = :monthYear")
    suspend fun deleteTransactionsByMonth(monthYear: String)

    @Query("DELETE FROM wallet_monthly_configs WHERE monthYear = :monthYear")
    suspend fun deleteWalletConfigsByMonth(monthYear: String)

    @Query("DELETE FROM category_budgets WHERE monthYear = :monthYear")
    suspend fun deleteBudgetsByMonth(monthYear: String)

    @Query("DELETE FROM category_budgets WHERE categoryId = :categoryId")
    suspend fun deleteBudgetsByCategory(categoryId: String)

    // Rollover: most recent wallet config strictly before a given month
    @Query("SELECT * FROM wallet_monthly_configs WHERE walletId = :walletId AND monthYear < :monthYear ORDER BY monthYear DESC LIMIT 1")
    suspend fun getLatestConfigBefore(walletId: String, monthYear: String): WalletMonthlyConfig?

    @Query("SELECT * FROM wallet_monthly_configs WHERE walletId = :walletId AND monthYear = :monthYear LIMIT 1")
    suspend fun getConfigForWalletMonth(walletId: String, monthYear: String): WalletMonthlyConfig?

    // Categories
    @Query("SELECT * FROM categories")
    fun getAllCategories(): Flow<List<Category>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: Category)

    @Update
    suspend fun updateCategory(category: Category)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategoryById(id: String)

    // Persons
    @Query("SELECT * FROM persons")
    fun getAllPersons(): Flow<List<Person>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPerson(person: Person)

    @Query("DELETE FROM persons WHERE id = :id")
    suspend fun deletePersonById(id: String)

    // Saving Goals
    @Query("SELECT * FROM saving_goals")
    fun getAllSavingGoals(): Flow<List<SavingGoal>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingGoal(goal: SavingGoal)

    @Update
    suspend fun updateSavingGoal(goal: SavingGoal)

    @Query("DELETE FROM saving_goals WHERE id = :id")
    suspend fun deleteSavingGoalById(id: String)

    // Budgets
    @Query("SELECT * FROM category_budgets WHERE monthYear = :monthYear")
    fun getBudgetsByMonth(monthYear: String): Flow<List<CategoryBudget>>

    @Query("SELECT * FROM category_budgets WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear")
    fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<CategoryBudget>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: CategoryBudget)
}
