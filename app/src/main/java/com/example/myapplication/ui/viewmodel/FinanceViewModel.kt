package com.example.myapplication.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.model.*
import com.example.myapplication.data.repository.FinanceRepository
import com.example.myapplication.util.round
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest

class FinanceViewModel(
    private val repository: FinanceRepository
) : ViewModel() {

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

    fun changeMonth(monthYear: String) {
        _currentMonthYear.value = monthYear
    }

    fun getTransactionsForRange(start: String, end: String): Flow<List<Transaction>> {
        return repository.getTransactionsForRange(start, end)
    }

    fun getBudgetsForRange(start: String, end: String): Flow<List<CategoryBudget>> {
        return repository.getBudgetsForRange(start, end)
    }

    fun importDataFromJson(json: String) {
        viewModelScope.launch {
            try {
                val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
                val adapter = moshi.adapter(MonthlyData::class.java)
                val data = adapter.fromJson(json)
                if (data != null) {
                    repository.saveMonthlyData(data)
                }
            } catch (e: Exception) {
                Log.e("FinanceViewModel", "Failed to import JSON data", e)
            }
        }
    }

    fun addWallet(name: String, balance: Double, colorHex: String, iconName: String) {
        viewModelScope.launch {
            val newWallet = Wallet(name = name, colorHex = colorHex, iconName = iconName)
            repository.addWallet(newWallet, balance.round(), currentMonthYear.value)
        }
    }

    fun updateWallet(wallet: Wallet, currentBalance: Double? = null) {
        viewModelScope.launch {
            repository.updateWallet(wallet)

            if (currentBalance != null) {
                val current = monthlyData.value
                // Correction: Adjust initialBalance so derived balance equals target currentBalance
                val currentDerived = current.getWalletBalance(wallet.id)
                val currentConfig = current.walletConfigs.find { it.walletId == wallet.id }
                val currentInitial = currentConfig?.initialBalance ?: 0.0
                val diff = currentBalance.round() - currentDerived
                repository.updateWalletConfig(wallet.id, current.monthYear, (currentInitial + diff).round())
            }
        }
    }

    suspend fun getWalletTransactionCount(walletId: String): Int {
        return repository.getWalletTransactionCount(walletId)
    }

    fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean) {
        viewModelScope.launch {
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

    fun addSavingGoal(name: String, targetAmount: Double, deadline: String? = null) {
        viewModelScope.launch {
            val newGoal = SavingGoal(name = name, targetAmount = targetAmount.round(), deadline = deadline)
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

    fun addTransfer(amount: Double, note: String, fromWalletId: String, toWalletId: String) {
        viewModelScope.launch {
            val roundedAmount = amount.round()
            val transferTransaction = Transaction(
                amount = roundedAmount,
                note = note,
                dateTimestamp = System.currentTimeMillis(),
                categoryId = toWalletId, // Use categoryId to store the target wallet ID for transfers
                walletId = fromWalletId, // Source
                type = TransactionType.TRANSFER,
                concept = "Transfer"
            )
            repository.insertTransaction(transferTransaction)
        }
    }

    fun addTransaction(amount: Double, note: String, categoryId: String, walletId: String, type: TransactionType, personId: String? = null, concept: String = "") {
        viewModelScope.launch {
            val roundedAmount = amount.round()
            val newTransaction = Transaction(
                amount = roundedAmount,
                note = note,
                dateTimestamp = System.currentTimeMillis(),
                categoryId = categoryId,
                walletId = walletId,
                type = type,
                personId = personId,
                concept = concept
            )
            repository.insertTransaction(newTransaction)
        }
    }

    fun deleteTransaction(transactionId: String) {
        viewModelScope.launch {
            repository.deleteTransaction(transactionId)
        }
    }

    fun updateTransaction(updatedTransaction: Transaction) {
        viewModelScope.launch {
            val finalTransaction = updatedTransaction.copy(amount = updatedTransaction.amount.round())
            repository.insertTransaction(finalTransaction)
        }
    }

    fun addPerson(name: String, colorHex: String) {
        viewModelScope.launch {
            val newPerson = Person(name = name, colorHex = colorHex)
            repository.addPerson(newPerson)
        }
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
