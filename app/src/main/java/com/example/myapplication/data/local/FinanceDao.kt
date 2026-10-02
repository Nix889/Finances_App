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
    fun getTransactionsByMonth(monthYear: String): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE type IN ('LOAN_GIVEN', 'LOAN_TAKEN')")
    fun getAllLoanTransactions(): Flow<List<Transaction>>

    @Query(
        "SELECT categoryId FROM transactions WHERE type = :type AND categoryId != '' AND dateTimestamp >= :cutoff " +
            "GROUP BY categoryId ORDER BY COUNT(*) DESC LIMIT :limit"
    )
    fun getRecentCategoryIds(type: TransactionType, cutoff: Long, limit: Int): Flow<List<String>>

    // ---- Saving pots & entries ----------------------------------------------------------------
    @Query("SELECT * FROM saving_pots ORDER BY sortOrder, name")
    fun getAllSavingPots(): Flow<List<SavingPot>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingPot(pot: SavingPot)

    @Query("SELECT * FROM saving_pots WHERE id = :id")
    suspend fun getSavingPotById(id: String): SavingPot?

    @Query("DELETE FROM saving_pots WHERE id = :id")
    suspend fun deleteSavingPotById(id: String)

    @Query("SELECT * FROM saving_pots WHERE walletId = :walletId")
    suspend fun getSavingPotsForWallet(walletId: String): List<SavingPot>

    @Query("DELETE FROM saving_pots WHERE walletId = :walletId")
    suspend fun deleteSavingPotsForWallet(walletId: String)

    @Query("SELECT * FROM saving_entries ORDER BY timestamp DESC")
    fun getAllSavingEntries(): Flow<List<SavingEntry>>

    @Query("SELECT * FROM saving_entries WHERE potId = :potId ORDER BY timestamp DESC")
    fun getSavingEntriesForPot(potId: String): Flow<List<SavingEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingEntry(entry: SavingEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingEntries(entries: List<SavingEntry>)

    @Query("SELECT * FROM saving_entries WHERE transactionId = :transactionId")
    suspend fun getSavingEntriesForTransaction(transactionId: String): List<SavingEntry>

    @Query(
        "DELETE FROM saving_entries WHERE transactionId IN " +
            "(SELECT id FROM transactions WHERE walletId = :walletId OR (type = 'TRANSFER' AND categoryId = :walletId))"
    )
    suspend fun deleteSavingEntriesForWalletTransactions(walletId: String)

    @Query("DELETE FROM saving_entries WHERE id = :id")
    suspend fun deleteSavingEntryById(id: String)

    @Query("DELETE FROM saving_entries WHERE transactionId = :transactionId")
    suspend fun deleteSavingEntriesForTransaction(transactionId: String)

    @Query("SELECT COALESCE(SUM(amount), 0.0) FROM saving_entries WHERE potId = :potId")
    suspend fun getSavingPotBalance(potId: String): Double

    @Query("UPDATE wallets SET isSavings = :isSavings WHERE id = :walletId")
    suspend fun setWalletSavings(walletId: String, isSavings: Boolean)

    // Legacy savings (pre-pots model). Only used to detect old data and for the one-time reset.
    @Query(
        "SELECT (SELECT COUNT(*) FROM saving_goals) + (SELECT COUNT(*) FROM saving_categories) + " +
            "(SELECT COUNT(*) FROM saving_category_budgets) + (SELECT COUNT(*) FROM monthly_saving_targets)"
    )
    fun countLegacySavingRows(): Flow<Int>

    @Query("UPDATE transactions SET savingGoalId = NULL WHERE savingGoalId IS NOT NULL")
    suspend fun clearTransactionGoalLinks()

    // ---- Backup / restore: whole-table snapshots and clears ---------------------------------
    @Query("SELECT * FROM saving_pots") suspend fun snapshotSavingPots(): List<SavingPot>
    @Query("SELECT * FROM saving_entries") suspend fun snapshotSavingEntries(): List<SavingEntry>
    @Query("DELETE FROM saving_entries") suspend fun clearSavingEntries()
    @Query("DELETE FROM saving_pots") suspend fun clearSavingPots()
    @Query("SELECT * FROM wallets") suspend fun snapshotWallets(): List<Wallet>
    @Query("SELECT * FROM wallet_monthly_configs") suspend fun snapshotWalletConfigs(): List<WalletMonthlyConfig>
    @Query("SELECT * FROM transactions") suspend fun snapshotTransactions(): List<Transaction>
    @Query("SELECT * FROM categories") suspend fun snapshotCategories(): List<Category>
    @Query("SELECT * FROM subcategories") suspend fun snapshotSubcategories(): List<Subcategory>
    @Query("SELECT * FROM persons") suspend fun snapshotPersons(): List<Person>
    @Query("SELECT * FROM saving_goals") suspend fun snapshotSavingGoals(): List<SavingGoal>
    @Query("SELECT * FROM category_budgets") suspend fun snapshotCategoryBudgets(): List<CategoryBudget>
    @Query("SELECT * FROM subcategory_budgets") suspend fun snapshotSubcategoryBudgets(): List<SubcategoryBudget>
    @Query("SELECT * FROM monthly_saving_targets") suspend fun snapshotMonthlySavingTargets(): List<MonthlySavingTarget>
    @Query("SELECT * FROM saving_categories") suspend fun snapshotSavingCategories(): List<SavingCategory>
    @Query("SELECT * FROM saving_category_budgets") suspend fun snapshotSavingCategoryBudgets(): List<SavingCategoryBudget>

    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM wallet_monthly_configs") suspend fun clearWalletConfigs()
    @Query("DELETE FROM category_budgets") suspend fun clearCategoryBudgets()
    @Query("DELETE FROM subcategory_budgets") suspend fun clearSubcategoryBudgets()
    @Query("DELETE FROM monthly_saving_targets") suspend fun clearMonthlySavingTargets()
    @Query("DELETE FROM saving_category_budgets") suspend fun clearSavingCategoryBudgets()
    @Query("DELETE FROM saving_goals") suspend fun clearSavingGoals()
    @Query("DELETE FROM saving_categories") suspend fun clearSavingCategories()
    @Query("DELETE FROM subcategories") suspend fun clearSubcategories()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM persons") suspend fun clearPersons()
    @Query("DELETE FROM wallets") suspend fun clearWallets()

    @Query("SELECT * FROM transactions WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear")
    fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear AND (walletId = :walletId OR (type = 'TRANSFER' AND categoryId = :walletId))")
    suspend fun getWalletTransactionsForRange(walletId: String, startMonthYear: String, endMonthYear: String): List<Transaction>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: Transaction)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<Transaction>)

    @Update
    suspend fun updateTransaction(transaction: Transaction)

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

    // Rollover: earliest wallet config strictly after a given month
    @Query("SELECT * FROM wallet_monthly_configs WHERE walletId = :walletId AND monthYear > :monthYear ORDER BY monthYear ASC LIMIT 1")
    suspend fun getLatestConfigAfter(walletId: String, monthYear: String): WalletMonthlyConfig?

    @Query("SELECT * FROM wallet_monthly_configs WHERE walletId = :walletId AND monthYear = :monthYear LIMIT 1")
    suspend fun getConfigForWalletMonth(walletId: String, monthYear: String): WalletMonthlyConfig?

    @Query("SELECT * FROM wallet_monthly_configs WHERE walletId = :walletId AND monthYear >= :monthYear")
    suspend fun getConfigsForWalletFrom(walletId: String, monthYear: String): List<WalletMonthlyConfig>

    @Query("SELECT MIN(monthYear) FROM wallet_monthly_configs WHERE walletId = :walletId")
    suspend fun getOldestConfigMonth(walletId: String): String?

    @Query("SELECT MAX(monthYear) FROM wallet_monthly_configs WHERE walletId = :walletId")
    suspend fun getLatestConfigMonth(walletId: String): String?

    // Categories
    @Query("SELECT * FROM categories")
    fun getAllCategories(): Flow<List<Category>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: Category)

    @Update
    suspend fun updateCategory(category: Category)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategoryById(id: String)

    // Subcategories
    @Query("SELECT * FROM subcategories")
    fun getAllSubcategories(): Flow<List<Subcategory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubcategory(subcategory: Subcategory)

    @Update
    suspend fun updateSubcategory(subcategory: Subcategory)

    @Query("DELETE FROM subcategories WHERE id = :id")
    suspend fun deleteSubcategoryById(id: String)

    @Query("UPDATE transactions SET subCategoryId = NULL WHERE subCategoryId = :subCategoryId")
    suspend fun clearSubcategoryFromTransactions(subCategoryId: String)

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

    @Query("SELECT * FROM monthly_saving_targets WHERE monthYear = :monthYear")
    fun getMonthlySavingTargetsByMonth(monthYear: String): Flow<List<MonthlySavingTarget>>

    @Query("SELECT * FROM monthly_saving_targets WHERE monthYear = :monthYear")
    suspend fun getMonthlySavingTargetsListByMonth(monthYear: String): List<MonthlySavingTarget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMonthlySavingTarget(target: MonthlySavingTarget)

    @Query("DELETE FROM monthly_saving_targets WHERE goalId = :goalId")
    suspend fun deleteMonthlySavingTargetsByGoal(goalId: String)

    @Query("DELETE FROM monthly_saving_targets WHERE monthYear = :monthYear")
    suspend fun deleteMonthlySavingTargetsByMonth(monthYear: String)

    // Budgets
    @Query("SELECT * FROM category_budgets WHERE monthYear = :monthYear")
    fun getBudgetsByMonth(monthYear: String): Flow<List<CategoryBudget>>

    @Query("SELECT * FROM category_budgets WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear")
    fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<CategoryBudget>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: CategoryBudget)

    // Subcategory Budgets
    @Query("SELECT * FROM subcategory_budgets WHERE monthYear = :monthYear")
    fun getSubcategoryBudgetsByMonth(monthYear: String): Flow<List<SubcategoryBudget>>

    @Query("SELECT * FROM subcategory_budgets WHERE monthYear = :monthYear")
    suspend fun getSubcategoryBudgetsListByMonth(monthYear: String): List<SubcategoryBudget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubcategoryBudget(budget: SubcategoryBudget)

    @Query("DELETE FROM subcategory_budgets WHERE subCategoryId = :subCategoryId")
    suspend fun deleteBudgetsBySubcategory(subCategoryId: String)

    @Query("DELETE FROM subcategory_budgets WHERE monthYear = :monthYear")
    suspend fun deleteSubcategoryBudgetsByMonth(monthYear: String)

    // Saving Categories
    @Query("SELECT * FROM saving_categories")
    fun getAllSavingCategories(): Flow<List<SavingCategory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingCategory(savingCategory: SavingCategory)

    @Update
    suspend fun updateSavingCategory(savingCategory: SavingCategory)

    @Query("DELETE FROM saving_categories WHERE id = :id")
    suspend fun deleteSavingCategoryById(id: String)

    // Saving Category Budgets
    @Query("SELECT * FROM saving_category_budgets WHERE monthYear = :monthYear")
    fun getSavingCategoryBudgetsByMonth(monthYear: String): Flow<List<SavingCategoryBudget>>

    @Query("SELECT * FROM saving_category_budgets WHERE monthYear = :monthYear")
    suspend fun getSavingCategoryBudgetsListByMonth(monthYear: String): List<SavingCategoryBudget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingCategoryBudget(budget: SavingCategoryBudget)

    @Query("DELETE FROM saving_category_budgets WHERE savingCategoryId = :savingCategoryId")
    suspend fun deleteBudgetsBySavingCategory(savingCategoryId: String)

    @Query("DELETE FROM saving_category_budgets WHERE monthYear = :monthYear")
    suspend fun deleteSavingCategoryBudgetsByMonth(monthYear: String)
}
