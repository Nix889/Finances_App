package com.example.myapplication.data.repository

import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.FrequentCombo
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.RecurringOccurrence
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.stats.ConceptTotal
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodBudgets
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.StatRow
import kotlinx.coroutines.flow.Flow

/*
 * Narrow, feature-sized views of the data layer. Each ViewModel / use case depends only on the ones
 * it needs, which keeps constructors honest and test fakes small. [FinanceRepository] extends all of
 * them, so one implementation (RoomFinanceRepository) serves every interface.
 */

/** The month shown on screen. */
interface MonthRepository {
    fun getMonthlyData(monthYear: String): Flow<MonthlyData>

    /** Makes sure every category has its default "General" subcategory. */
    suspend fun reconcileGeneralSubcategories()
}

interface WalletRepository {
    suspend fun seedInitialData(
        wallets: List<Wallet>,
        categories: List<Category>,
        persons: List<Person>,
        initialBalances: Map<String, Double>
    )

    /** Creates the wallet with its entered balance as its first balance checkpoint (in its creation month). */
    suspend fun addWallet(wallet: Wallet, initialBalance: Double)
    suspend fun updateWallet(wallet: Wallet)

    /** Asserts that [walletId] held [balance] at the start of [monthYear]; replaces a checkpoint of that month. */
    suspend fun setBalanceCheckpoint(walletId: String, monthYear: String, balance: Double)

    /** Removes a checkpoint; refuses (returns false) to remove a wallet's last one. */
    suspend fun removeBalanceCheckpoint(walletId: String, monthYear: String): Boolean
    suspend fun getWalletTransactionCount(walletId: String): Int
    suspend fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean)
    suspend fun setWalletSavings(walletId: String, isSavings: Boolean)
    suspend fun setWalletArchived(walletId: String, archived: Boolean)
    suspend fun getSavingPotsForWallet(walletId: String): List<SavingPot>

    /** Every wallet's balance checkpoints and monthly nets, for the balance-history screens (re-emits on any change). */
    fun getBalanceTimeline(): Flow<BalanceTimeline>
}

interface TransactionRepository {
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
    suspend fun getSavingEntriesForTransaction(transactionId: String): List<SavingEntry>

    /** Most-used category ids for [type] since [cutoff] (epoch millis), most frequent first. */
    fun getRecentCategoryIds(type: TransactionType, cutoff: Long, limit: Int): Flow<List<String>>

    /** The most used ways of recording an expense or income since [cutoff], most used first. */
    fun getFrequentCombos(cutoff: Long, limit: Int): Flow<List<FrequentCombo>>
    fun getAllLoanTransactions(): Flow<List<Transaction>>
}

/** Categories, subcategories, persons and the monthly budgets. */
interface CatalogRepository {
    suspend fun addCategory(category: Category)
    suspend fun updateCategory(category: Category)
    suspend fun deleteCategory(categoryId: String)

    suspend fun addSubcategory(subcategory: Subcategory)
    suspend fun updateSubcategory(subcategory: Subcategory)
    suspend fun deleteSubcategory(subCategoryId: String)

    suspend fun addPerson(person: Person)
    suspend fun deletePerson(personId: String)

    suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double)
    suspend fun updateSubcategoryBudget(subCategoryId: String, monthYear: String, amount: Double, percentage: Double? = null)

    /** The subcategory budgets set for [monthYear]. */
    suspend fun getSubcategoryBudgets(monthYear: String): List<SubcategoryBudget>

    /** Sets several subcategory budgets of [monthYear] at once (subcategory id -> amount), in one transaction. */
    suspend fun setSubcategoryBudgets(monthYear: String, amounts: Map<String, Double>)
}

interface SavingsRepository {
    fun getSavingPots(): Flow<List<SavingPot>>
    fun getSavingEntries(): Flow<List<SavingEntry>>
    fun getSavingEntriesForPot(potId: String): Flow<List<SavingEntry>>
    suspend fun saveSavingPot(pot: SavingPot)
    suspend fun deleteSavingPot(potId: String)
    suspend fun addSavingEntry(entry: SavingEntry)
    suspend fun addSavingEntries(entries: List<SavingEntry>)
    suspend fun deleteSavingEntry(entryId: String)
    suspend fun deleteSavingEntriesForTransaction(transactionId: String)
    suspend fun getSavingPotBalance(potId: String): Double

}

/** Recurring rules (monthly suggestions) and the record of what was done with each month's occurrence. */
interface RecurringRepository {
    fun getRecurringRules(): Flow<List<RecurringRule>>
    fun getRecurringOccurrences(): Flow<List<RecurringOccurrence>>
    suspend fun getRecurringRule(ruleId: String): RecurringRule?
    suspend fun saveRecurringRule(rule: RecurringRule)

    /** Deletes the rule and its occurrence records (recorded transactions stay). */
    suspend fun deleteRecurringRule(ruleId: String)
    suspend fun saveOccurrence(occurrence: RecurringOccurrence)
    suspend fun clearOccurrence(ruleId: String, monthYear: String)
}

interface BackupRepository {
    /** Complete snapshot of every table, for backup/export. */
    suspend fun readBackup(currencyCode: String): BackupBundle

    /** Replaces ALL data with [bundle] in a single transaction (all-or-nothing). */
    suspend fun restoreBackup(bundle: BackupBundle)

    /** Full-month replace, used only by the one-time import of per-month JSON files left by the pre-Room app. */
    suspend fun saveMonthlyData(monthlyData: MonthlyData)
}

interface StatsRepository {
    /** Category and subcategory budgets stored for the months of [period]. */
    fun getBudgets(period: Period): Flow<PeriodBudgets>

    /** Transactions of [period] narrowed by [filter], newest first (drill-down from Statistics). */
    fun getTransactionsForPeriod(period: Period, filter: PeriodFilter = PeriodFilter()): Flow<List<Transaction>>

    /** Transactions of [period] summed per month/type/category/subcategory/wallet (see `data/stats`). */
    fun getStatRows(period: Period): Flow<List<StatRow>>

    /** The [limit] biggest expense concepts of [period], grouped case-insensitively. */
    fun getTopConcepts(period: Period, limit: Int = 10): Flow<List<ConceptTotal>>
}
