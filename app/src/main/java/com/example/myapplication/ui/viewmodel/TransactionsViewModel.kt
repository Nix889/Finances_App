package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.repository.CatalogRepository
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.data.savings.PotEntryPlan
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.PotActions
import com.example.myapplication.domain.QuickPick
import com.example.myapplication.domain.QuickPicks
import com.example.myapplication.domain.RecordTransactions
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/**
 * The transaction list and the entry form (create, batch, edit, duplicate). Writes and Undo run on
 * the app scope so they finish even after the screen closes.
 */
class TransactionsViewModel(
    private val month: MonthSession,
    savings: SavingsSession,
    balance: BalanceSession,
    private val record: RecordTransactions,
    private val pots: PotActions,
    private val transactions: TransactionRepository,
    private val catalog: CatalogRepository,
    private val appScope: AppScope,
    private val pickStore: QuickPicks? = null
) : ViewModel() {

    /** Shortcuts that fill in type, category, subcategory and wallet (pinned first, then the most used). */
    val quickPicks: StateFlow<List<QuickPick>> = pickStore?.picks ?: MutableStateFlow(emptyList())

    fun togglePin(pick: QuickPick) {
        pickStore?.togglePin(pick)
    }

    val currentMonthYear: StateFlow<String> = month.currentMonthYear
    val monthlyData: StateFlow<MonthlyData> = month.monthlyData
    val savingPots: StateFlow<List<SavingPot>> = savings.pots
    val savingEntries: StateFlow<List<SavingEntry>> = savings.entries
    val potBalances: StateFlow<Map<String, Double>> = savings.potBalances
    val walletReserved: StateFlow<Map<String, Double>> = savings.walletReserved

    /** Balance checkpoints; the entry form hints when a date is before a wallet's first one. */
    val balanceTimeline: StateFlow<BalanceTimeline> = balance.timeline

    fun changeMonth(monthYear: String) = month.changeMonth(monthYear)

    /** A transaction of any month (the editor may be opened from a screen that is not showing that month). */
    suspend fun transactionById(id: String): Transaction? = transactions.getTransactionById(id)

    /** @param potPlans pot entries to create per transaction id (from the entry form's pot choice). */
    fun addTransactions(list: List<Transaction>, potPlans: Map<String, List<PotEntryPlan>> = emptyMap()) {
        appScope.launch { record.add(list, potPlans) }
    }

    /** @param original the row before the edit; when given, an Undo is offered that restores it. */
    fun updateTransaction(updated: Transaction, original: Transaction? = null, potPlan: List<PotEntryPlan> = emptyList()) {
        appScope.launch { record.update(updated, original, potPlan) }
    }

    fun deleteTransaction(transactionId: String) {
        appScope.launch { record.delete(transactionId) }
    }

    fun applySuggestions(allocations: Map<String, Double>, note: String) {
        appScope.launch { pots.applySuggestions(allocations, note) }
    }

    /** @return the new person's id, so callers can select it immediately. */
    fun addPerson(name: String, colorHex: String): String {
        val person = Person(name = name, colorHex = colorHex)
        appScope.launch { catalog.addPerson(person) }
        return person.id
    }

    private val recentCategoryFlows = mutableMapOf<TransactionType, StateFlow<List<String>>>()

    /**
     * Most-used categories for [type] over roughly the last 90 days (top [limit]); drives the
     * "Recent" chip row in the entry form. One shared, lazily started flow per type, backed by a
     * single aggregate query instead of loading months of transactions into every form.
     */
    fun recentCategoryIds(type: TransactionType, limit: Int = 5): Flow<List<String>> =
        recentCategoryFlows.getOrPut(type) {
            flow {
                val cutoff = System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000
                emitAll(transactions.getRecentCategoryIds(type, cutoff, limit))
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        }

    fun getTendencyAmount(categoryId: String, subCategoryId: String?): Double? {
        val matching = monthlyData.value.transactions.filter {
            it.categoryId == categoryId && (subCategoryId == null || it.subCategoryId == subCategoryId) && it.amount > 0.0
        }
        if (matching.isEmpty()) return null
        return matching.map { it.amount }.average()
    }
}
