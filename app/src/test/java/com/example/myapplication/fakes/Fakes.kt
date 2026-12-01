package com.example.myapplication.fakes

import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.repository.BackupRepository
import com.example.myapplication.data.repository.CatalogRepository
import com.example.myapplication.data.repository.MonthRepository
import com.example.myapplication.data.repository.SavingsRepository
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.repository.WalletRepository
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.BudgetRolloverStore
import com.example.myapplication.domain.UndoEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Collects everything posted on [AppEvents] so tests can inspect messages and run Undo. */
class EventLog(events: AppEvents, scope: CoroutineScope) {
    val items = mutableListOf<UndoEvent>()

    init {
        // Unconfined: the collector is subscribed before the first post, which a replay-less flow needs.
        scope.launch(Dispatchers.Unconfined) { events.events.collect { items += it } }
    }

    val messages: List<String> get() = items.map { it.message }
}

class FakeTransactionRepository : TransactionRepository {
    val transactions = linkedMapOf<String, Transaction>()
    val entries = mutableListOf<SavingEntry>()

    override suspend fun insertTransaction(transaction: Transaction) {
        transactions[transaction.id] = transaction
    }

    override suspend fun insertTransactions(transactions: List<Transaction>) = transactions.forEach { insertTransaction(it) }

    override suspend fun insertTransactionsWithEntries(transactions: List<Transaction>, entries: Map<String, List<SavingEntry>>) {
        transactions.forEach { tx ->
            this.transactions[tx.id] = tx
            this.entries.removeAll { it.transactionId == tx.id }
            this.entries += entries[tx.id].orEmpty()
        }
    }

    override suspend fun deleteTransaction(transactionId: String) = deleteTransactions(listOf(transactionId))

    override suspend fun deleteTransactions(transactionIds: List<String>) {
        transactionIds.forEach { id ->
            transactions.remove(id)
            entries.removeAll { it.transactionId == id }
        }
    }

    override suspend fun getTransactionById(transactionId: String): Transaction? = transactions[transactionId]

    override suspend fun getSavingEntriesForTransaction(transactionId: String): List<SavingEntry> =
        entries.filter { it.transactionId == transactionId }

    override fun getRecentCategoryIds(type: TransactionType, cutoff: Long, limit: Int): Flow<List<String>> = flowOf(emptyList())

    val frequent = MutableStateFlow<List<com.example.myapplication.data.model.FrequentCombo>>(emptyList())

    override fun getFrequentCombos(cutoff: Long, limit: Int): Flow<List<com.example.myapplication.data.model.FrequentCombo>> = frequent

    val loans = kotlinx.coroutines.flow.MutableStateFlow<List<Transaction>>(emptyList())

    override fun getAllLoanTransactions(): Flow<List<Transaction>> = loans
}

class FakeSavingsRepository : SavingsRepository {
    val pots = MutableStateFlow<List<SavingPot>>(emptyList())
    val entries = MutableStateFlow<List<SavingEntry>>(emptyList())

    override fun getSavingPots(): Flow<List<SavingPot>> = pots
    override fun getSavingEntries(): Flow<List<SavingEntry>> = entries
    override fun getSavingEntriesForPot(potId: String): Flow<List<SavingEntry>> = entries.map { list -> list.filter { it.potId == potId } }

    override suspend fun saveSavingPot(pot: SavingPot) {
        pots.value = pots.value.filterNot { it.id == pot.id } + pot
    }

    override suspend fun deleteSavingPot(potId: String) {
        pots.value = pots.value.filterNot { it.id == potId }
        entries.value = entries.value.filterNot { it.potId == potId }
    }

    override suspend fun addSavingEntry(entry: SavingEntry) {
        entries.value = entries.value + entry
    }

    override suspend fun addSavingEntries(entries: List<SavingEntry>) {
        this.entries.value = this.entries.value + entries
    }

    override suspend fun deleteSavingEntry(entryId: String) {
        entries.value = entries.value.filterNot { it.id == entryId }
    }

    override suspend fun deleteSavingEntriesForTransaction(transactionId: String) {
        entries.value = entries.value.filterNot { it.transactionId == transactionId }
    }

    override suspend fun getSavingPotBalance(potId: String): Double = entries.value.filter { it.potId == potId }.sumOf { it.amount }


}

class FakeWalletRepository : WalletRepository {
    val updated = mutableListOf<Wallet>()
    val deleted = mutableListOf<Pair<String, Boolean>>()
    val potsByWallet = mutableMapOf<String, List<SavingPot>>()
    val timeline = kotlinx.coroutines.flow.MutableStateFlow(com.example.myapplication.data.balance.BalanceTimeline())
    val checkpointCalls = mutableListOf<Triple<String, String, Double>>()
    val removedCheckpoints = mutableListOf<Pair<String, String>>()
    var removeResult = true

    override suspend fun seedInitialData(
        wallets: List<Wallet>, categories: List<Category>, persons: List<Person>, initialBalances: Map<String, Double>
    ) = Unit

    override suspend fun addWallet(wallet: Wallet, initialBalance: Double) = Unit
    override suspend fun updateWallet(wallet: Wallet) {
        updated += wallet
    }

    override suspend fun setBalanceCheckpoint(walletId: String, monthYear: String, balance: Double) {
        checkpointCalls += Triple(walletId, monthYear, balance)
    }
    override suspend fun removeBalanceCheckpoint(walletId: String, monthYear: String): Boolean {
        removedCheckpoints += walletId to monthYear
        return removeResult
    }

    override fun getBalanceTimeline(): Flow<com.example.myapplication.data.balance.BalanceTimeline> = timeline
    override suspend fun getWalletTransactionCount(walletId: String): Int = 0
    override suspend fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean) {
        deleted += walletId to alsoDeleteTransactions
    }

    override suspend fun setWalletSavings(walletId: String, isSavings: Boolean) = Unit
    val archivedCalls = mutableListOf<Pair<String, Boolean>>()
    override suspend fun setWalletArchived(walletId: String, archived: Boolean) {
        archivedCalls += walletId to archived
    }
    override suspend fun getSavingPotsForWallet(walletId: String): List<SavingPot> = potsByWallet[walletId].orEmpty()
}

open class FakeCatalogRepository : CatalogRepository {
    /** Budgets per month, as stored. */
    val budgets = mutableMapOf<String, List<com.example.myapplication.data.model.SubcategoryBudget>>()
    val applied = mutableListOf<Pair<String, Map<String, Double>>>()
    val deletedPersons = mutableListOf<String>()

    override suspend fun addCategory(category: Category) = Unit
    override suspend fun updateCategory(category: Category) = Unit
    override suspend fun deleteCategory(categoryId: String) = Unit
    override suspend fun addSubcategory(subcategory: Subcategory) = Unit
    override suspend fun updateSubcategory(subcategory: Subcategory) = Unit
    override suspend fun deleteSubcategory(subCategoryId: String) = Unit
    override suspend fun addPerson(person: Person) = Unit
    override suspend fun deletePerson(personId: String) {
        deletedPersons += personId
    }
    override suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double) = Unit
    override suspend fun updateSubcategoryBudget(subCategoryId: String, monthYear: String, amount: Double, percentage: Double?) = Unit
    override suspend fun getSubcategoryBudgets(monthYear: String) = budgets[monthYear].orEmpty()
    override suspend fun setSubcategoryBudgets(monthYear: String, amounts: Map<String, Double>) {
        applied += monthYear to amounts
    }
}

class FakeMonthRepository : MonthRepository {
    val requestedMonths = mutableListOf<String>()
    var reconcileCalls = 0
    /** False: the database never answers (a cold start before the first query returns). */
    var answers = true
    private val data = mutableMapOf<String, MutableStateFlow<MonthlyData>>()

    fun dataFor(month: String): MutableStateFlow<MonthlyData> = data.getOrPut(month) { MutableStateFlow(MonthlyData(month)) }

    override fun getMonthlyData(monthYear: String): Flow<MonthlyData> {
        requestedMonths += monthYear
        if (!answers) return kotlinx.coroutines.flow.flow { kotlinx.coroutines.awaitCancellation() }
        return dataFor(monthYear)
    }

    override suspend fun reconcileGeneralSubcategories() {
        reconcileCalls++
    }
}

class FakeBackupRepository : BackupRepository {
    var restored: BackupBundle? = null
    var savedMonth: MonthlyData? = null
    var restoreFails = false
    var bundle = BackupBundle()

    override suspend fun readBackup(currencyCode: String): BackupBundle = bundle.copy(currencyCode = currencyCode)

    override suspend fun restoreBackup(bundle: BackupBundle) {
        if (restoreFails) throw IllegalStateException("boom")
        restored = bundle
    }

    override suspend fun saveMonthlyData(monthlyData: MonthlyData) {
        savedMonth = monthlyData
    }
}

class FakeRolloverStore(var last: String? = null) : BudgetRolloverStore {
    override fun lastConfirmedMonth(): String? = last
    override fun setLastConfirmedMonth(month: String) {
        last = month
    }
}

class FakeStatsRepository : com.example.myapplication.data.repository.StatsRepository {
    val requestedPeriods = mutableListOf<com.example.myapplication.data.stats.Period>()
    val requestedDrillDowns = mutableListOf<Pair<com.example.myapplication.data.stats.Period, com.example.myapplication.data.stats.PeriodFilter>>()
    var concepts: List<com.example.myapplication.data.stats.ConceptTotal> = emptyList()
    var budgets = com.example.myapplication.data.stats.PeriodBudgets()
    private val rows = mutableMapOf<com.example.myapplication.data.stats.Period, MutableStateFlow<List<com.example.myapplication.data.stats.StatRow>>>()
    private val transactions = MutableStateFlow<List<Transaction>>(emptyList())

    fun rowsFor(period: com.example.myapplication.data.stats.Period) = rows.getOrPut(period) { MutableStateFlow(emptyList()) }

    override fun getStatRows(period: com.example.myapplication.data.stats.Period): Flow<List<com.example.myapplication.data.stats.StatRow>> {
        requestedPeriods += period
        return rowsFor(period)
    }

    override fun getTopConcepts(period: com.example.myapplication.data.stats.Period, limit: Int) = flowOf(concepts)

    override fun getBudgets(period: com.example.myapplication.data.stats.Period) = flowOf(budgets)

    override fun getTransactionsForPeriod(
        period: com.example.myapplication.data.stats.Period,
        filter: com.example.myapplication.data.stats.PeriodFilter
    ): Flow<List<Transaction>> {
        requestedDrillDowns += period to filter
        return transactions
    }
}

class FakeRecurringRepository : com.example.myapplication.data.repository.RecurringRepository {
    val rules = MutableStateFlow<List<com.example.myapplication.data.model.RecurringRule>>(emptyList())
    val occurrences = MutableStateFlow<List<com.example.myapplication.data.model.RecurringOccurrence>>(emptyList())

    override fun getRecurringRules(): Flow<List<com.example.myapplication.data.model.RecurringRule>> = rules
    override fun getRecurringOccurrences(): Flow<List<com.example.myapplication.data.model.RecurringOccurrence>> = occurrences
    override suspend fun getRecurringRule(ruleId: String) = rules.value.firstOrNull { it.id == ruleId }

    override suspend fun saveRecurringRule(rule: com.example.myapplication.data.model.RecurringRule) {
        rules.value = rules.value.filterNot { it.id == rule.id } + rule
    }

    override suspend fun deleteRecurringRule(ruleId: String) {
        rules.value = rules.value.filterNot { it.id == ruleId }
        occurrences.value = occurrences.value.filterNot { it.ruleId == ruleId }
    }

    override suspend fun saveOccurrence(occurrence: com.example.myapplication.data.model.RecurringOccurrence) {
        occurrences.value = occurrences.value.filterNot { it.ruleId == occurrence.ruleId && it.monthYear == occurrence.monthYear } + occurrence
    }

    override suspend fun clearOccurrence(ruleId: String, monthYear: String) {
        occurrences.value = occurrences.value.filterNot { it.ruleId == ruleId && it.monthYear == monthYear }
    }
}
