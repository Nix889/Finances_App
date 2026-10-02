package com.example.myapplication.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.model.*
import com.example.myapplication.data.repository.FinanceRepository
import com.example.myapplication.data.backup.BACKUP_FORMAT_VERSION
import com.example.myapplication.data.backup.BackupCodec
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.savings.PotEntryPlan
import com.example.myapplication.data.savings.plannedSavings
import com.example.myapplication.data.savings.potBalances
import com.example.myapplication.data.savings.walletReserved
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import java.time.YearMonth

/** A reversible action the UI can offer through a snackbar ("Saved · Undo"). */
data class UndoEvent(val message: String, val undo: (() -> Unit)? = null)

class FinanceViewModel(
    private val repository: FinanceRepository
) : ViewModel() {

    private val _undoEvents = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 8)
    /** Collected once at the app root, which shows the snackbar and runs [UndoEvent.undo]. */
    val undoEvents: SharedFlow<UndoEvent> = _undoEvents.asSharedFlow()

    private val _currentMonthYear = MutableStateFlow(LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM")))
    val currentMonthYear: StateFlow<String> = _currentMonthYear.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val monthlyData: StateFlow<MonthlyData> = _currentMonthYear
        .flatMapLatest { monthYear ->
            flow {
                // Seeds this month's wallet balances from the previous month's ending
                // balance before the first emission, so balances carry forward instead
                // of silently resetting to zero when the user navigates to a new month.
                repository.ensureMonthSeeded(monthYear)
                emitAll(repository.getMonthlyData(monthYear))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MonthlyData(_currentMonthYear.value))

    val allLoanTransactions: StateFlow<List<Transaction>> = repository.getAllLoanTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Shows a plain snackbar message (no Undo) through the app-wide snackbar host. */
    fun postMessage(message: String) {
        _undoEvents.tryEmit(UndoEvent(message))
    }

    /** Serialises the whole database to backup JSON. */
    suspend fun createBackupJson(currencyCode: String): String = withContext(Dispatchers.Default) {
        BackupCodec.toJson(repository.readBackup(currencyCode))
    }

    /** CSV of one month's transactions ("yyyy-MM") or of all when [monthYear] is null. */
    suspend fun createCsv(monthYear: String?, currencyCode: String): String = withContext(Dispatchers.Default) {
        BackupCodec.toCsv(repository.readBackup(currencyCode), monthYear)
    }

    /**
     * Restores a backup file (replaces ALL data) or, for older exports, imports a single month.
     * @return a message describing the result, suitable for a snackbar.
     */
    suspend fun restoreFromText(text: String): String = withContext(Dispatchers.Default) {
        val bundle = BackupCodec.fromJson(text)
        when {
            bundle != null && bundle.backupVersion > BACKUP_FORMAT_VERSION ->
                "This backup was made by a newer version of the app."
            bundle != null -> try {
                repository.restoreBackup(bundle)
                "Backup restored (${bundle.transactions.size} transactions)."
            } catch (e: Exception) {
                Log.e("FinanceViewModel", "Backup restore failed", e)
                "Restore failed; your existing data was not changed."
            }
            else -> try {
                val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
                val data = moshi.adapter(MonthlyData::class.java).fromJson(text)
                if (data != null) {
                    repository.saveMonthlyData(data)
                    "Imported ${data.monthYear}."
                } else "That file is not a valid export."
            } catch (e: Exception) {
                Log.e("FinanceViewModel", "Failed to import JSON data", e)
                "That file is not a valid export."
            }
        }
    }

    // ---- Saving pots ------------------------------------------------------------------------
    val savingPots: StateFlow<List<SavingPot>> = repository.getSavingPots()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savingEntries: StateFlow<List<SavingEntry>> = repository.getSavingEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** potId -> balance (sum of its entries). */
    val potBalances: StateFlow<Map<String, Double>> = combine(savingPots, savingEntries) { pots, entries ->
        potBalances(pots, entries)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** walletId -> amount reserved by that wallet's active pots. */
    val walletReserved: StateFlow<Map<String, Double>> = combine(savingPots, potBalances) { pots, balances ->
        pots.map { it.walletId }.distinct().associateWith { walletReserved(it, pots, balances) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** True while rows from the pre-pots savings model exist (the redesign intro is shown until reset). */
    val hasLegacySavings: StateFlow<Boolean> = repository.legacySavingRowCount()
        .map { it > 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun entriesForPot(potId: String): Flow<List<SavingEntry>> = repository.getSavingEntriesForPot(potId)

    /** "Planned savings this month": the fixed monthly amounts of active pots. */
    val plannedSavings: StateFlow<Double> = savingPots
        .map { plannedSavings(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /**
     * Applies accepted savings suggestions (pot id -> amount) as entries of source SUGGESTION in the
     * current month, with a single Undo for the whole batch.
     */
    fun applySuggestions(allocations: Map<String, Double>, note: String) {
        val valid = allocations.filterValues { it > 0.0 }
        if (valid.isEmpty()) return
        viewModelScope.launch {
            val entries = valid.map { (potId, amount) -> newPotEntry(potId, amount.round(), EntrySource.SUGGESTION, note) }
            repository.addSavingEntries(entries)
            val total = entries.sumOf { it.amount }
            _undoEvents.tryEmit(UndoEvent("Reserved ${formatCurrency(total)} for ${entries.size} pot(s)") {
                viewModelScope.launch { entries.forEach { repository.deleteSavingEntry(it.id) } }
            })
        }
    }

    /** Creates or updates a pot (name, kind, target, wallet, appearance, rule). */
    fun savePot(pot: SavingPot) {
        viewModelScope.launch {
            repository.saveSavingPot(
                pot.copy(
                    name = pot.name.trim(),
                    targetAmount = if (pot.kind == PotKind.GOAL) pot.targetAmount?.round() else null,
                    ruleValue = pot.ruleValue.round()
                )
            )
        }
    }

    /** Reserves [amount] of the pot's savings wallet for the pot. Offers Undo. */
    fun allocateToPot(
        potId: String,
        amount: Double,
        note: String = "",
        source: EntrySource = EntrySource.ALLOCATION
    ) {
        val value = amount.round()
        if (value <= 0.0) return
        viewModelScope.launch {
            val entry = newPotEntry(potId, value, source, note)
            repository.addSavingEntry(entry)
            _undoEvents.tryEmit(UndoEvent("Reserved ${formatCurrency(value)}") {
                viewModelScope.launch { repository.deleteSavingEntry(entry.id) }
            })
        }
    }

    /** Releases up to [amount] (never more than the pot holds) back to the wallet's spendable part. */
    fun withdrawFromPot(potId: String, amount: Double, note: String = "") {
        viewModelScope.launch {
            val balance = repository.getSavingPotBalance(potId)
            val value = minOf(amount.round(), balance)
            if (value <= 0.0) return@launch
            val entry = newPotEntry(potId, -value, EntrySource.WITHDRAWAL, note)
            repository.addSavingEntry(entry)
            _undoEvents.tryEmit(UndoEvent("Released ${formatCurrency(value)}") {
                viewModelScope.launch { repository.deleteSavingEntry(entry.id) }
            })
        }
    }

    /** Archives a pot, releasing whatever it still holds so the wallet's reserved amount drops. */
    fun archivePot(potId: String) {
        viewModelScope.launch {
            val pot = savingPots.value.find { it.id == potId } ?: return@launch
            val balance = repository.getSavingPotBalance(potId)
            if (balance > 0.0) repository.addSavingEntry(newPotEntry(potId, -balance, EntrySource.WITHDRAWAL, "Archived"))
            repository.saveSavingPot(pot.copy(archived = true))
        }
    }

    fun restorePot(potId: String) {
        viewModelScope.launch {
            val pot = savingPots.value.find { it.id == potId } ?: return@launch
            repository.saveSavingPot(pot.copy(archived = false))
        }
    }

    /** Permanently deletes an archived pot together with its history. */
    fun deletePot(potId: String) {
        viewModelScope.launch { repository.deleteSavingPot(potId) }
    }

    private fun newPotEntry(potId: String, amount: Double, source: EntrySource, note: String): SavingEntry {
        val now = System.currentTimeMillis()
        return SavingEntry(
            potId = potId, amount = amount, timestamp = now,
            monthYear = YearMonth.now().toString(), source = source, note = note
        )
    }

    /** Discards the old savings data (goals, subcategories, allocations, targets, goal links). */
    fun startFreshSavings() {
        viewModelScope.launch {
            repository.startFreshSavings()
            postMessage("Savings reset. Create your first pot.")
        }
    }

    fun changeMonth(monthYear: String) {
        _currentMonthYear.value = monthYear
    }

    fun getTransactionsForRange(start: String, end: String): Flow<List<Transaction>> {
        return repository.getTransactionsForRange(start, end)
    }

    fun getBudgetsForRange(start: String, end: String): Flow<List<CategoryBudget>> {
        return repository.getBudgetsForRange(start, end)
    }

    fun addWallet(name: String, balance: Double, colorHex: String, iconName: String, isSavings: Boolean = false) {
        viewModelScope.launch {
            val newWallet = Wallet(name = name, colorHex = colorHex, iconName = iconName, isSavings = isSavings)
            repository.addWallet(newWallet, balance.round(), currentMonthYear.value)
        }
    }

    fun updateWallet(wallet: Wallet, currentBalance: Double? = null) {
        viewModelScope.launch {
            var toSave = wallet
            val before = monthlyData.value.wallets.find { it.id == wallet.id }
            if (before?.isSavings == true && !wallet.isSavings &&
                repository.getSavingPotsForWallet(wallet.id).any { !it.archived }
            ) {
                // A wallet that still hosts pots stays a savings wallet.
                toSave = wallet.copy(isSavings = true)
                postMessage("This wallet still has savings pots. Archive them before it stops being a savings wallet.")
            }
            repository.updateWallet(toSave)

            if (currentBalance != null) {
                val current = monthlyData.value
                val currentDerived = current.getWalletBalance(wallet.id)
                val diff = currentBalance.round() - currentDerived
                
                if (diff != 0.0) {
                    addTransaction(
                        amount = diff,
                        note = "Manual Balance Adjustment",
                        categoryId = "",
                        walletId = wallet.id,
                        type = TransactionType.ADJUSTMENT,
                        concept = "Balance Adjustment"
                    )
                }
            }
        }
    }

    suspend fun getWalletTransactionCount(walletId: String): Int {
        return repository.getWalletTransactionCount(walletId)
    }

    fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean) {
        viewModelScope.launch {
            if (repository.getSavingPotsForWallet(walletId).any { !it.archived }) {
                postMessage("This wallet has savings pots. Archive or withdraw them before deleting it.")
                return@launch
            }
            repository.deleteWallet(walletId, alsoDeleteTransactions)
        }
    }

    fun updateCategory(category: Category) {
        viewModelScope.launch {
            repository.updateCategory(category)
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCategory(categoryId)
        }
    }

    fun updateCategoryBudget(categoryId: String, budget: Double) {
        viewModelScope.launch {
            repository.updateCategoryBudget(categoryId, currentMonthYear.value, budget.round())
        }
    }

    fun addSubcategory(name: String, categoryId: String, iconName: String? = null) {
        viewModelScope.launch {
            val newSubcategory = Subcategory(name = name, categoryId = categoryId, iconName = iconName)
            repository.addSubcategory(newSubcategory)
        }
    }

    fun updateSubcategory(subcategory: Subcategory) {
        viewModelScope.launch {
            repository.updateSubcategory(subcategory)
        }
    }

    fun deleteSubcategory(subCategoryId: String) {
        viewModelScope.launch {
            repository.deleteSubcategory(subCategoryId)
        }
    }

    fun updateSubcategoryBudget(subCategoryId: String, budget: Double, percentage: Double? = null) {
        viewModelScope.launch {
            repository.updateSubcategoryBudget(subCategoryId, currentMonthYear.value, budget.round(), percentage)
        }
    }

    fun updateMonthlySavingTarget(goalId: String, targetAmount: Double) {
        viewModelScope.launch {
            repository.updateMonthlySavingTarget(goalId, currentMonthYear.value, targetAmount.round())
        }
    }

    fun updateSavingCategoryBudget(savingCategoryId: String, budget: Double, percentage: Double? = null) {
        viewModelScope.launch {
            repository.updateSavingCategoryBudget(savingCategoryId, currentMonthYear.value, budget.round(), percentage)
        }
    }

    fun addSavingCategory(name: String, iconName: String = "Savings", colorHex: String = "#4CAF50") {
        viewModelScope.launch {
            val newCategory = SavingCategory(name = name, iconName = iconName, colorHex = colorHex)
            repository.addSavingCategory(newCategory)
        }
    }

    fun updateSavingCategory(savingCategory: SavingCategory) {
        viewModelScope.launch {
            repository.updateSavingCategory(savingCategory)
        }
    }

    fun deleteSavingCategory(savingCategoryId: String) {
        viewModelScope.launch {
            repository.deleteSavingCategory(savingCategoryId)
        }
    }

    fun addSavingGoal(name: String, targetAmount: Double, savingCategoryId: String, deadline: String? = null) {
        viewModelScope.launch {
            val newGoal = SavingGoal(name = name, targetAmount = targetAmount.round(), savingCategoryId = savingCategoryId, deadline = deadline)
            repository.addSavingGoal(newGoal)
        }
    }

    fun updateSavingGoal(goal: SavingGoal) {
        viewModelScope.launch {
            repository.updateSavingGoal(goal.copy(targetAmount = goal.targetAmount.round(), currentAmount = goal.currentAmount.round()))
        }
    }

    fun deleteSavingGoal(goalId: String) {
        viewModelScope.launch {
            repository.deleteSavingGoal(goalId)
        }
    }

    fun addTransfer(amount: Double, note: String, fromWalletId: String, toWalletId: String, timestamp: Long = System.currentTimeMillis()) {
        viewModelScope.launch {
            val roundedAmount = amount.round()
            val transferTransaction = Transaction(
                amount = roundedAmount,
                note = note,
                dateTimestamp = timestamp,
                categoryId = toWalletId, // Use categoryId to store the target wallet ID for transfers
                walletId = fromWalletId, // Source
                type = TransactionType.TRANSFER,
                concept = "Transfer"
            )
            repository.insertTransaction(transferTransaction)
        }
    }

    private val _showBudgetConfirmation = MutableStateFlow(false)
    val showBudgetConfirmation: StateFlow<Boolean> = _showBudgetConfirmation.asStateFlow()

    fun checkMonthlyBudgetConfirmation(context: Context) {
        val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
        val lastConfirmed = prefs.getString("last_confirmed_budget_month", "")
        val realWorldCurrentMonth = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
        if (currentMonthYear.value == realWorldCurrentMonth && lastConfirmed != realWorldCurrentMonth) {
            _showBudgetConfirmation.value = true
        }
    }

    fun confirmMonthlyBudget(context: Context, copyFromPreviousMonth: Boolean) {
        val currentMonth = currentMonthYear.value
        val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("last_confirmed_budget_month", currentMonth).apply()
        _showBudgetConfirmation.value = false

        if (copyFromPreviousMonth) {
            viewModelScope.launch {
                val prevMonth = try {
                    YearMonth.parse(currentMonth).minusMonths(1).toString()
                } catch (e: Exception) { "" }
                if (prevMonth.isNotBlank()) {
                    repository.copyBudgetsFromPreviousMonth(prevMonth, currentMonth)
                }
            }
        }
    }

    fun dismissBudgetConfirmation(context: Context) {
        val currentMonth = currentMonthYear.value
        val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("last_confirmed_budget_month", currentMonth).apply()
        _showBudgetConfirmation.value = false
    }

    fun addTransaction(
        amount: Double,
        note: String,
        categoryId: String,
        walletId: String,
        type: TransactionType,
        personId: String? = null,
        concept: String = "",
        subCategoryId: String? = null,
        timestamp: Long = System.currentTimeMillis(),
        savingPotId: String? = null
    ) {
        viewModelScope.launch {
            val roundedAmount = amount.round()
            val newTransaction = Transaction(
                amount = roundedAmount,
                note = note,
                dateTimestamp = timestamp,
                categoryId = categoryId,
                walletId = walletId,
                type = type,
                personId = personId,
                concept = concept,
                subCategoryId = subCategoryId,
                savingPotId = savingPotId
            )
            repository.insertTransaction(newTransaction)
        }
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            val original = repository.getTransactionById(transactionId) ?: return@launch
            val linkedEntries = repository.getSavingEntriesForTransaction(transactionId)
            repository.deleteTransaction(transactionId)
            _undoEvents.tryEmit(UndoEvent("Transaction deleted") {
                viewModelScope.launch {
                    repository.insertTransactionsWithEntries(listOf(original), mapOf(original.id to linkedEntries))
                }
            })
        }
    }

    /** Turns planned pot changes for [tx] into stored entries dated like the transaction. */
    private fun entriesFor(tx: Transaction, plans: List<PotEntryPlan>): List<SavingEntry> {
        val month = java.time.Instant.ofEpochMilli(tx.dateTimestamp).atZone(java.time.ZoneId.systemDefault())
            .let { YearMonth.from(it).toString() }
        return plans.map {
            SavingEntry(
                potId = it.potId, amount = it.amount, timestamp = tx.dateTimestamp, monthYear = month,
                source = it.source, note = tx.concept, transactionId = tx.id
            )
        }
    }

    /** @param potPlans pot entries to create per transaction id (from the entry form's pot choice). */
    fun addTransactions(transactions: List<Transaction>, potPlans: Map<String, List<PotEntryPlan>> = emptyMap()) {
        viewModelScope.launch {
            val rounded = transactions.map { it.copy(amount = it.amount.round()) }
            repository.insertTransactionsWithEntries(rounded, rounded.associate { it.id to entriesFor(it, potPlans[it.id].orEmpty()) })
            val ids = rounded.map { it.id }
            _undoEvents.tryEmit(UndoEvent(if (ids.size == 1) "Transaction saved" else "${ids.size} transactions saved") {
                viewModelScope.launch { repository.deleteTransactions(ids) }
            })
        }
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
                emitAll(repository.getRecentCategoryIds(type, cutoff, limit))
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        }

    fun getTendencyAmount(categoryId: String, subCategoryId: String?): Double? {
        val txs = monthlyData.value.transactions.filter {
            it.categoryId == categoryId && (subCategoryId == null || it.subCategoryId == subCategoryId) && it.amount > 0.0
        }
        if (txs.isEmpty()) return null
        return txs.map { it.amount }.average()
    }

    /** @param original the row before the edit; when given, an Undo is offered that restores it. */
    fun updateTransaction(
        updatedTransaction: Transaction,
        original: Transaction? = null,
        potPlan: List<PotEntryPlan> = emptyList()
    ) {
        viewModelScope.launch {
            val finalTransaction = updatedTransaction.copy(amount = updatedTransaction.amount.round())
            val originalEntries = original?.let { repository.getSavingEntriesForTransaction(it.id) }.orEmpty()
            repository.insertTransactionsWithEntries(
                listOf(finalTransaction),
                mapOf(finalTransaction.id to entriesFor(finalTransaction, potPlan))
            )
            if (original != null) {
                _undoEvents.tryEmit(UndoEvent("Changes saved") {
                    viewModelScope.launch {
                        repository.insertTransactionsWithEntries(listOf(original), mapOf(original.id to originalEntries))
                    }
                })
            }
        }
    }

    /** @return the new person's id, so callers can select it immediately. */
    fun addPerson(name: String, colorHex: String): String {
        val newPerson = Person(name = name, colorHex = colorHex)
        viewModelScope.launch { repository.addPerson(newPerson) }
        return newPerson.id
    }

    fun deletePerson(personId: String) {
        viewModelScope.launch {
            repository.deletePerson(personId)
        }
    }

    fun addCategory(name: String, iconName: String, colorHex: String, type: TransactionType) {
        viewModelScope.launch {
            val newCategory = Category(name = name, iconName = iconName, colorHex = colorHex, type = type)
            repository.addCategory(newCategory)
        }
    }

    fun seedInitialData(wallets: List<Wallet>, categories: List<Category>, persons: List<Person> = emptyList(), initialBalances: Map<String, Double> = emptyMap()) {
        viewModelScope.launch {
            repository.seedInitialData(wallets, categories, persons, currentMonthYear.value, initialBalances)
        }
    }

    fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double) {
        viewModelScope.launch {
            repository.updateWalletConfig(walletId, monthYear, initialBalance)
        }
    }
}
