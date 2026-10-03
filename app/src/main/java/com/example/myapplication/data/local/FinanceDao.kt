package com.example.myapplication.data.local

import androidx.room.*
import com.example.myapplication.data.model.*
import com.example.myapplication.data.balance.WalletMonthDelta
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.stats.ConceptTotal
import com.example.myapplication.data.stats.StatRow
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    // Wallets
    @Query("SELECT * FROM wallets")
    fun getAllWallets(): Flow<List<Wallet>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWallet(wallet: Wallet)

    // ---- Wallet balance checkpoints (wallet_monthly_configs) and monthly nets --------------------
    @Query("SELECT * FROM wallet_monthly_configs")
    fun getAllWalletConfigs(): Flow<List<WalletMonthlyConfig>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWalletConfig(config: WalletMonthlyConfig)

    @Query("DELETE FROM wallet_monthly_configs WHERE walletId = :walletId AND monthYear = :monthYear")
    suspend fun deleteWalletConfig(walletId: String, monthYear: String)

    @Query("SELECT COUNT(*) FROM wallet_monthly_configs WHERE walletId = :walletId")
    suspend fun countWalletConfigs(walletId: String): Int

    /** Net effect of every transaction on every wallet per month; mirrors `signedEffect` in `data/balance`. */
    @Query(WALLET_MONTH_DELTAS_SQL)
    fun getWalletMonthDeltas(): Flow<List<WalletMonthDelta>>

    @Query(WALLET_MONTH_DELTAS_SQL)
    suspend fun getWalletMonthDeltasOnce(): List<WalletMonthDelta>

    @Query("SELECT * FROM wallets WHERE id = :id")
    suspend fun getWalletById(id: String): Wallet?

    @Query("DELETE FROM wallets WHERE id = :id")
    suspend fun deleteWalletById(id: String)

    @Update
    suspend fun updateWallet(wallet: Wallet)

    @Delete
    suspend fun deleteWallet(wallet: Wallet)

    @Query("SELECT COUNT(*) FROM transactions WHERE walletId = :walletId OR toWalletId = :walletId")
    suspend fun countTransactionsForWallet(walletId: String): Int

    @Query("DELETE FROM transactions WHERE walletId = :walletId OR toWalletId = :walletId")
    suspend fun deleteTransactionsForWallet(walletId: String)

    @Query("DELETE FROM wallet_monthly_configs WHERE walletId = :walletId")
    suspend fun deleteWalletConfigsForWallet(walletId: String)

    // Transactions
    @Query("SELECT * FROM transactions WHERE monthYear = :monthYear ORDER BY dateTimestamp DESC")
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
            "(SELECT id FROM transactions WHERE walletId = :walletId OR toWalletId = :walletId)"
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

    // ---- Recurring rules & occurrences --------------------------------------------------------
    @Query("SELECT * FROM recurring_rules ORDER BY dayOfMonth, concept")
    fun getRecurringRules(): Flow<List<RecurringRule>>

    @Query("SELECT * FROM recurring_rules WHERE id = :id")
    suspend fun getRecurringRule(id: String): RecurringRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurringRule(rule: RecurringRule)

    @Query("DELETE FROM recurring_rules WHERE id = :id")
    suspend fun deleteRecurringRule(id: String)

    @Query("DELETE FROM recurring_occurrences WHERE ruleId = :ruleId")
    suspend fun deleteOccurrencesForRule(ruleId: String)

    @Query("SELECT id FROM recurring_rules WHERE walletId = :walletId OR toWalletId = :walletId")
    suspend fun getRecurringRuleIdsForWallet(walletId: String): List<String>

    @Query("SELECT * FROM recurring_occurrences")
    fun getRecurringOccurrences(): Flow<List<RecurringOccurrence>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurringOccurrence(occurrence: RecurringOccurrence)

    @Query("DELETE FROM recurring_occurrences WHERE ruleId = :ruleId AND monthYear = :monthYear")
    suspend fun deleteRecurringOccurrence(ruleId: String, monthYear: String)

    @Query("SELECT * FROM recurring_rules") suspend fun snapshotRecurringRules(): List<RecurringRule>
    @Query("SELECT * FROM recurring_occurrences") suspend fun snapshotRecurringOccurrences(): List<RecurringOccurrence>
    @Query("DELETE FROM recurring_rules") suspend fun clearRecurringRules()
    @Query("DELETE FROM recurring_occurrences") suspend fun clearRecurringOccurrences()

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

    /** Transactions of a period (epoch millis, end exclusive), newest first, narrowed by the optional filters. */
    @Query(
        "SELECT * FROM transactions WHERE dateTimestamp >= :startMillis AND dateTimestamp < :endMillis " +
            "AND (:categoryId IS NULL OR categoryId = :categoryId) " +
            "AND (:subCategoryId IS NULL OR subCategoryId = :subCategoryId) " +
            "AND (:withoutSubcategory = 0 OR subCategoryId IS NULL) " +
            "AND (:type IS NULL OR type = :type) " +
            "AND (:walletId IS NULL OR walletId = :walletId) " +
            "ORDER BY dateTimestamp DESC"
    )
    fun getTransactionsForPeriod(
        startMillis: Long,
        endMillis: Long,
        categoryId: String?,
        subCategoryId: String?,
        withoutSubcategory: Int,
        type: String?,
        walletId: String?
    ): Flow<List<Transaction>>

    @Query("SELECT * FROM subcategory_budgets WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear")
    fun getSubcategoryBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<SubcategoryBudget>>


    // ---- Statistics aggregates (bounds are epoch millis: start inclusive, end exclusive) ----------
    @Query(
        "SELECT monthYear, type, categoryId, subCategoryId, walletId, SUM(amount) AS total, COUNT(*) AS count " +
            "FROM transactions WHERE dateTimestamp >= :startMillis AND dateTimestamp < :endMillis " +
            "GROUP BY monthYear, type, categoryId, subCategoryId, walletId"
    )
    fun getStatRows(startMillis: Long, endMillis: Long): Flow<List<StatRow>>

    /** Expenses grouped by trimmed, case-insensitive concept (SQLite `LOWER` is ASCII-only), biggest first. */
    @Query(
        "SELECT MIN(TRIM(concept)) AS concept, SUM(amount) AS total, COUNT(*) AS count " +
            "FROM transactions WHERE type = 'EXPENSE' AND TRIM(concept) != '' " +
            "AND dateTimestamp >= :startMillis AND dateTimestamp < :endMillis " +
            "GROUP BY LOWER(TRIM(concept)) ORDER BY SUM(amount) DESC LIMIT :limit"
    )
    fun getTopConcepts(startMillis: Long, endMillis: Long, limit: Int): Flow<List<ConceptTotal>>

    @Query("SELECT * FROM transactions WHERE monthYear BETWEEN :startMonthYear AND :endMonthYear AND (walletId = :walletId OR toWalletId = :walletId)")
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

    @Query("DELETE FROM category_budgets WHERE monthYear = :monthYear")
    suspend fun deleteBudgetsByMonth(monthYear: String)

    @Query("DELETE FROM category_budgets WHERE categoryId = :categoryId")
    suspend fun deleteBudgetsByCategory(categoryId: String)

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
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingGoal(goal: SavingGoal)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMonthlySavingTarget(target: MonthlySavingTarget)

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
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingCategory(savingCategory: SavingCategory)

    // Saving Category Budgets
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingCategoryBudget(budget: SavingCategoryBudget)

}

/** Per wallet and month: net of every transaction touching it (source side, plus the destination side of transfers). */
internal const val WALLET_MONTH_DELTAS_SQL =
    "SELECT wid AS walletId, monthYear, SUM(delta) AS delta FROM (" +
        "SELECT walletId AS wid, monthYear, " +
        "CASE WHEN type IN ('INCOME', 'LOAN_TAKEN', 'ADJUSTMENT') THEN amount ELSE -amount END AS delta " +
        "FROM transactions " +
        "UNION ALL " +
        "SELECT toWalletId AS wid, monthYear, amount AS delta FROM transactions WHERE toWalletId IS NOT NULL" +
        ") GROUP BY wid, monthYear"
