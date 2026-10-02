package com.example.myapplication.data.repository

import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.SavingCategory
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingGoal
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.Flow

interface FinanceRepository {
    fun getMonthlyData(monthYear: String): Flow<MonthlyData>
    fun getAllLoanTransactions(): Flow<List<Transaction>>
    // ---- Saving pots ------------------------------------------------------------------------
    fun getSavingPots(): Flow<List<SavingPot>>
    fun getSavingEntries(): Flow<List<SavingEntry>>
    fun getSavingEntriesForPot(potId: String): Flow<List<SavingEntry>>
    suspend fun saveSavingPot(pot: SavingPot)
    suspend fun deleteSavingPot(potId: String)
    suspend fun addSavingEntry(entry: SavingEntry)
    suspend fun addSavingEntries(entries: List<SavingEntry>)
    suspend fun deleteSavingEntry(entryId: String)
    suspend fun getSavingEntriesForTransaction(transactionId: String): List<SavingEntry>
    suspend fun deleteSavingEntriesForTransaction(transactionId: String)
    suspend fun getSavingPotBalance(potId: String): Double
    suspend fun getSavingPotsForWallet(walletId: String): List<SavingPot>
    suspend fun setWalletSavings(walletId: String, isSavings: Boolean)

    /** Emits the number of rows left in the pre-pots savings tables (0 once "start fresh" ran). */
    fun legacySavingRowCount(): Flow<Int>

    /** Discards the old goals/subcategories/allocations/targets and goal links (one transaction). */
    suspend fun startFreshSavings()

    /** Complete snapshot of every table, for backup/export. */
    suspend fun readBackup(currencyCode: String): BackupBundle

    /** Replaces ALL data with [bundle] in a single transaction (all-or-nothing). */
    suspend fun restoreBackup(bundle: BackupBundle)
    /** Most-used category ids for [type] since [cutoff] (epoch millis), most frequent first. */
    fun getRecentCategoryIds(type: TransactionType, cutoff: Long, limit: Int): Flow<List<String>>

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
    suspend fun insertTransactions(transactions: List<Transaction>)

    /**
     * Inserts/updates [transactions] and replaces the pot entries linked to each of them with
     * `entries[transaction.id]` (none when absent), all in one transaction.
     */
    suspend fun insertTransactionsWithEntries(transactions: List<Transaction>, entries: Map<String, List<SavingEntry>>)
    suspend fun deleteTransaction(transactionId: String)
    suspend fun deleteTransactions(transactionIds: List<String>)
    suspend fun getTransactionById(transactionId: String): Transaction?

    suspend fun addCategory(category: Category)
    suspend fun updateCategory(category: Category)
    suspend fun deleteCategory(categoryId: String)

    suspend fun addSubcategory(subcategory: Subcategory)
    suspend fun updateSubcategory(subcategory: Subcategory)
    suspend fun deleteSubcategory(subCategoryId: String)

    suspend fun addPerson(person: Person)
    suspend fun deletePerson(personId: String)

    suspend fun addSavingGoal(goal: SavingGoal)
    suspend fun updateSavingGoal(goal: SavingGoal)
    suspend fun deleteSavingGoal(goalId: String)

    suspend fun addSavingCategory(savingCategory: SavingCategory)
    suspend fun updateSavingCategory(savingCategory: SavingCategory)
    suspend fun deleteSavingCategory(savingCategoryId: String)

    suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double)
    suspend fun updateSubcategoryBudget(subCategoryId: String, monthYear: String, amount: Double, percentage: Double? = null)
    suspend fun updateSavingCategoryBudget(savingCategoryId: String, monthYear: String, amount: Double, percentage: Double? = null)
    suspend fun updateMonthlySavingTarget(goalId: String, monthYear: String, targetAmount: Double)
    suspend fun copyBudgetsFromPreviousMonth(fromMonthYear: String, toMonthYear: String)
    suspend fun reconcileGeneralSubcategories()
}
