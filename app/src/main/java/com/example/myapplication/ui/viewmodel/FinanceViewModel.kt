package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.model.*
import com.example.myapplication.data.repository.FinanceRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.math.BigDecimal
import java.math.RoundingMode

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest

fun Double.round(decimals: Int = 2): Double {
    return if (this.isNaN() || this.isInfinite()) 0.0
    else BigDecimal(this.toString()).setScale(decimals, RoundingMode.HALF_UP).toDouble()
}

class FinanceViewModel(
    private val repository: FinanceRepository
) : ViewModel() {

    private val _currentMonthYear = MutableStateFlow(LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM")))
    val currentMonthYear: StateFlow<String> = _currentMonthYear.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val monthlyData: StateFlow<MonthlyData> = _currentMonthYear
        .flatMapLatest { monthYear -> repository.getMonthlyData(monthYear) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MonthlyData(_currentMonthYear.value))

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
                e.printStackTrace()
            }
        }
    }

    fun closeMonthAndRollover() {
        // Feature removed - functionality integrated into dynamic range loading
    }

    fun addWallet(name: String, balance: Double, colorHex: String, iconName: String) {
        viewModelScope.launch {
            val current = monthlyData.value
            val newWallet = Wallet(name = name, colorHex = colorHex, iconName = iconName)
            val updatedWallets = current.wallets + newWallet
            repository.saveMonthlyData(current.copy(wallets = updatedWallets))
            repository.updateWalletConfig(newWallet.id, current.monthYear, balance.round())
        }
    }

    fun updateWallet(wallet: Wallet, currentBalance: Double? = null) {
        viewModelScope.launch {
            repository.updateWallet(wallet)
            
            val current = monthlyData.value
            if (currentBalance != null) {
                // Correction: Adjust initialBalance so derived balance equals target currentBalance
                val currentDerived = current.getWalletBalance(wallet.id)
                val currentConfig = current.walletConfigs.find { it.walletId == wallet.id }
                val currentInitial = currentConfig?.initialBalance ?: 0.0
                val diff = currentBalance.round() - currentDerived
                repository.updateWalletConfig(wallet.id, current.monthYear, (currentInitial + diff).round())
            }
        }
    }

    fun deleteWallet(walletId: String) {
        viewModelScope.launch {
            repository.deleteWallet(walletId)
        }
    }

    fun updateCategory(category: Category) {
        viewModelScope.launch {
            val current = monthlyData.value
            val updatedCategories = current.categories.map { if (it.id == category.id) category else it }
            repository.saveMonthlyData(current.copy(categories = updatedCategories))
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            val current = monthlyData.value
            val updatedCategories = current.categories.filter { it.id != categoryId }
            repository.saveMonthlyData(current.copy(categories = updatedCategories))
        }
    }

    fun updateCategoryBudget(categoryId: String, budget: Double) {
        viewModelScope.launch {
            val current = monthlyData.value
            val updatedBudgets = current.categoryBudgets.toMutableMap().apply {
                put(categoryId, budget.round())
            }
            repository.saveMonthlyData(current.copy(categoryBudgets = updatedBudgets))
        }
    }

    fun addSavingGoal(name: String, targetAmount: Double, deadline: String? = null) {
        viewModelScope.launch {
            val current = monthlyData.value
            val newGoal = SavingGoal(name = name, targetAmount = targetAmount.round(), deadline = deadline)
            val updatedGoals = current.savingGoals + newGoal
            repository.saveMonthlyData(current.copy(savingGoals = updatedGoals))
        }
    }

    fun updateSavingGoal(goal: SavingGoal) {
        viewModelScope.launch {
            val current = monthlyData.value
            val roundedGoal = goal.copy(targetAmount = goal.targetAmount.round())
            val updatedGoals = current.savingGoals.map { if (it.id == roundedGoal.id) roundedGoal else it }
            repository.saveMonthlyData(current.copy(savingGoals = updatedGoals))
        }
    }

    fun deleteSavingGoal(goalId: String) {
        viewModelScope.launch {
            val current = monthlyData.value
            val updatedGoals = current.savingGoals.filter { it.id != goalId }
            repository.saveMonthlyData(current.copy(savingGoals = updatedGoals))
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
                monthYear = currentMonthYear.value
            )
            repository.insertTransaction(transferTransaction)
        }
    }

    fun addTransaction(amount: Double, note: String, categoryId: String, walletId: String, type: TransactionType, personId: String? = null) {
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
                monthYear = currentMonthYear.value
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
            val newAmount = updatedTransaction.amount.round()
            val finalTransaction = updatedTransaction.copy(amount = newAmount)
            repository.insertTransaction(finalTransaction)
        }
    }

    fun addPerson(name: String, colorHex: String) {
        viewModelScope.launch {
            val current = monthlyData.value
            val newPerson = Person(name = name, colorHex = colorHex)
            val updatedPersons = current.persons + newPerson
            repository.saveMonthlyData(current.copy(persons = updatedPersons))
        }
    }

    fun deletePerson(personId: String) {
        viewModelScope.launch {
            val current = monthlyData.value
            val updatedPersons = current.persons.filter { it.id != personId }
            repository.saveMonthlyData(current.copy(persons = updatedPersons))
        }
    }
    
    fun addCategory(name: String, iconName: String, colorHex: String, type: TransactionType) {
        viewModelScope.launch {
            val current = monthlyData.value
            val newCategory = Category(name = name, iconName = iconName, colorHex = colorHex, type = type)
            val updatedCategories = current.categories + newCategory
            repository.saveMonthlyData(current.copy(categories = updatedCategories))
        }
    }

    fun seedInitialData(wallets: List<Wallet>, categories: List<Category>, persons: List<Person> = emptyList()) {
        viewModelScope.launch {
            val current = monthlyData.value
            val updatedData = current.copy(
                wallets = wallets,
                categories = categories,
                persons = persons
            )
            repository.saveMonthlyData(updatedData)
        }
    }

    fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double) {
        viewModelScope.launch {
            repository.updateWalletConfig(walletId, monthYear, initialBalance)
        }
    }

    init {
        // No auto-seeding in init to prevent race conditions during setup.
        // Seeding is handled by SetupWizardScreen or on-demand.
    }
}
