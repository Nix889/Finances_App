package com.example.myapplication.data.repository

import com.example.myapplication.data.local.FinanceDao
import com.example.myapplication.data.model.*
import kotlinx.coroutines.flow.*

class RoomFinanceRepository(
    private val financeDao: FinanceDao
) : FinanceRepository {

    override fun getMonthlyData(monthYear: String): Flow<MonthlyData> {
        return combine(
            financeDao.getAllWallets(),
            financeDao.getWalletConfigsByMonth(monthYear),
            financeDao.getTransactionsByMonth(monthYear),
            financeDao.getAllCategories(),
            financeDao.getAllPersons(),
            financeDao.getAllSavingGoals(),
            financeDao.getBudgetsByMonth(monthYear)
        ) { flows: Array<Any> ->
            val wallets = flows[0] as List<Wallet>
            val configs = flows[1] as List<WalletMonthlyConfig>
            val transactions = flows[2] as List<com.example.myapplication.data.model.Transaction>
            val categories = flows[3] as List<Category>
            val persons = flows[4] as List<Person>
            val savingGoals = flows[5] as List<SavingGoal>
            val budgets = flows[6] as List<CategoryBudget>

            MonthlyData(
                monthYear = monthYear,
                wallets = wallets,
                walletConfigs = configs,
                transactions = transactions,
                categories = categories,
                persons = persons,
                categoryBudgets = budgets.associate { it.categoryId to it.budgetAmount },
                savingGoals = savingGoals
            )
        }
    }

    override suspend fun saveMonthlyData(monthlyData: MonthlyData) {
        saveDataToSql(monthlyData)
    }

    override suspend fun importFromJson(jsonContent: String) {
        // This is now handled by the repository directly in some cases, 
        // but let's make it robust here if called.
    }

    suspend fun clearMonthData(monthYear: String) {
        // We might need to add a way to clear specific month data to avoid merges
        // For now, we'll focus on making saveMonthlyData more robust.
    }

    override fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<Transaction>> {
        return financeDao.getTransactionsForRange(startMonthYear, endMonthYear)
    }

    override fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<CategoryBudget>> {
        return financeDao.getBudgetsForRange(startMonthYear, endMonthYear)
    }

    override suspend fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double) {
        val config = WalletMonthlyConfig(walletId = walletId, monthYear = monthYear, initialBalance = initialBalance)
        financeDao.insertWalletConfig(config)
    }

    override suspend fun insertTransaction(transaction: Transaction) {
        financeDao.insertTransaction(transaction)
    }

    override suspend fun deleteTransaction(transactionId: String) {
        financeDao.deleteTransactionById(transactionId)
    }

    override suspend fun deleteWallet(walletId: String) {
        financeDao.deleteWalletById(walletId)
    }

    override suspend fun updateWallet(wallet: Wallet) {
        financeDao.updateWallet(wallet)
    }

    private suspend fun saveDataToSql(monthlyData: MonthlyData) {
        // Clear existing month-specific data to prevent merging/duplicates during import/save
        financeDao.deleteTransactionsByMonth(monthlyData.monthYear)
        financeDao.deleteWalletConfigsByMonth(monthlyData.monthYear)
        financeDao.deleteBudgetsByMonth(monthlyData.monthYear)

        monthlyData.wallets.forEach { financeDao.insertWallet(it) }
        
        // Handle legacy imports: If configs are missing but wallets have legacy balances, 
        // calculate the initial balance for this month.
        if (monthlyData.walletConfigs.isEmpty() && monthlyData.wallets.any { it.legacyBalance != 0.0 }) {
            monthlyData.wallets.forEach { wallet ->
                // Calculate delta from transactions in this monthlyData
                var delta = 0.0
                monthlyData.transactions.forEach { tx ->
                    if (tx.walletId == wallet.id || (tx.type == TransactionType.TRANSFER && tx.categoryId == wallet.id)) {
                        when (tx.type) {
                            TransactionType.INCOME, TransactionType.LOAN_TAKEN -> delta += tx.amount
                            TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> delta -= tx.amount
                            TransactionType.TRANSFER -> {
                                if (tx.walletId == wallet.id) delta -= tx.amount
                                if (tx.categoryId == wallet.id) delta += tx.amount
                            }
                        }
                    }
                }
                val calculatedInitial = wallet.legacyBalance - delta
                financeDao.insertWalletConfig(WalletMonthlyConfig(
                    walletId = wallet.id,
                    monthYear = monthlyData.monthYear,
                    initialBalance = Math.round(calculatedInitial * 100.0) / 100.0
                ))
            }
        } else {
            monthlyData.walletConfigs.forEach { financeDao.insertWalletConfig(it) }
        }

        monthlyData.categories.forEach { financeDao.insertCategory(it) }
        monthlyData.persons.forEach { financeDao.insertPerson(it) }
        monthlyData.savingGoals.forEach { financeDao.insertSavingGoal(it) }
        monthlyData.categoryBudgets.forEach { (catId, amount) ->
            financeDao.insertBudget(CategoryBudget(catId, monthlyData.monthYear, amount))
        }
        monthlyData.transactions.forEach { 
            val t = if (it.monthYear.isEmpty()) it.copy(monthYear = monthlyData.monthYear) else it
            financeDao.insertTransaction(t) 
        }
    }
    
    // Additional granular methods can be added here as needed
}
