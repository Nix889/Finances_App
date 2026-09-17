package com.example.myapplication.data.repository

import androidx.room.withTransaction
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.local.FinanceDao
import com.example.myapplication.data.model.*
import com.example.myapplication.util.round
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class RoomFinanceRepository(
    private val db: AppDatabase
) : FinanceRepository {

    private val dao: FinanceDao = db.financeDao()

    override fun getAllLoanTransactions(): Flow<List<Transaction>> = dao.getAllLoanTransactions()

    override fun getMonthlyData(monthYear: String): Flow<MonthlyData> {
        return combine(
            dao.getAllWallets(),
            dao.getWalletConfigsByMonth(monthYear),
            dao.getTransactionsByMonth(monthYear),
            dao.getAllCategories(),
            dao.getAllPersons(),
            dao.getAllSavingGoals(),
            dao.getBudgetsByMonth(monthYear)
        ) { flows: Array<Any> ->
            val wallets = flows[0] as List<Wallet>
            val configs = flows[1] as List<WalletMonthlyConfig>
            val transactions = flows[2] as List<Transaction>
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

    override suspend fun ensureMonthSeeded(monthYear: String) {
        val wallets = dao.getAllWallets().first()
        db.withTransaction {
            wallets.forEach { wallet ->
                val existing = dao.getConfigForWalletMonth(wallet.id, monthYear)
                if (existing == null) {
                    val seeded = rollForwardBalance(wallet.id, monthYear)
                    dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthYear, seeded))
                }
            }
        }
    }

    /**
     * Carries a wallet's balance forward: finds the most recent month that already has an
     * explicit initial balance, then sums every transaction from that month through the
     * month immediately before [monthYear] on top of it. Falls back to 0.0 only for a wallet
     * that has never had a config anywhere (i.e. genuinely new, no history to carry forward).
     */
    private suspend fun rollForwardBalance(walletId: String, monthYear: String): Double {
        val previous = dao.getLatestConfigBefore(walletId, monthYear) ?: return 0.0
        val rangeEnd = YearMonth.parse(monthYear).minusMonths(1).toString()
        val txs = dao.getWalletTransactionsForRange(walletId, previous.monthYear, rangeEnd)
        return applyDelta(previous.initialBalance, walletId, txs)
    }

    private fun applyDelta(initial: Double, walletId: String, transactions: List<Transaction>): Double {
        var current = initial
        transactions.forEach { tx ->
            if (tx.walletId == walletId || (tx.type == TransactionType.TRANSFER && tx.categoryId == walletId)) {
                when (tx.type) {
                    TransactionType.INCOME, TransactionType.LOAN_TAKEN -> current += tx.amount
                    TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> current -= tx.amount
                    TransactionType.TRANSFER -> {
                        if (tx.walletId == walletId) current -= tx.amount
                        if (tx.categoryId == walletId) current += tx.amount
                    }
                }
            }
        }
        return current.round()
    }

    override suspend fun saveMonthlyData(monthlyData: MonthlyData) {
        db.withTransaction {
            dao.deleteTransactionsByMonth(monthlyData.monthYear)
            dao.deleteWalletConfigsByMonth(monthlyData.monthYear)
            dao.deleteBudgetsByMonth(monthlyData.monthYear)

            monthlyData.wallets.forEach { dao.insertWallet(it) }

            // Legacy-import path: pre-Room JSON exports stored a running "balance" on the
            // wallet itself instead of a per-month WalletMonthlyConfig. Reconstruct the
            // initial balance for this month from that legacy balance minus this month's
            // own transaction deltas so imported data lands on the correct number.
            if (monthlyData.walletConfigs.isEmpty() && monthlyData.wallets.any { it.legacyBalance != 0.0 }) {
                monthlyData.wallets.forEach { wallet ->
                    val delta = monthlyData.transactions.sumDeltaFor(wallet.id)
                    val calculatedInitial = (wallet.legacyBalance - delta).round()
                    dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthlyData.monthYear, calculatedInitial))
                }
            } else {
                monthlyData.walletConfigs.forEach { dao.insertWalletConfig(it) }
            }

            monthlyData.categories.forEach { dao.insertCategory(it) }
            monthlyData.persons.forEach { dao.insertPerson(it) }
            monthlyData.savingGoals.forEach { dao.insertSavingGoal(it) }
            monthlyData.categoryBudgets.forEach { (catId, amount) ->
                dao.insertBudget(CategoryBudget(catId, monthlyData.monthYear, amount.round()))
            }
            monthlyData.transactions.forEach {
                val t = if (it.monthYear.isEmpty()) it.copy(monthYear = monthlyData.monthYear) else it
                dao.insertTransaction(t)
            }
        }
    }

    private fun List<Transaction>.sumDeltaFor(walletId: String): Double {
        var delta = 0.0
        forEach { tx ->
            if (tx.walletId == walletId || (tx.type == TransactionType.TRANSFER && tx.categoryId == walletId)) {
                when (tx.type) {
                    TransactionType.INCOME, TransactionType.LOAN_TAKEN -> delta += tx.amount
                    TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> delta -= tx.amount
                    TransactionType.TRANSFER -> {
                        if (tx.walletId == walletId) delta -= tx.amount
                        if (tx.categoryId == walletId) delta += tx.amount
                    }
                }
            }
        }
        return delta
    }

    override fun getTransactionsForRange(startMonthYear: String, endMonthYear: String): Flow<List<Transaction>> =
        dao.getTransactionsForRange(startMonthYear, endMonthYear)

    override fun getBudgetsForRange(startMonthYear: String, endMonthYear: String): Flow<List<CategoryBudget>> =
        dao.getBudgetsForRange(startMonthYear, endMonthYear)

    override suspend fun seedInitialData(
        wallets: List<Wallet>,
        categories: List<Category>,
        persons: List<Person>,
        monthYear: String,
        initialBalances: Map<String, Double>
    ) {
        db.withTransaction {
            wallets.forEach { dao.insertWallet(it) }
            categories.forEach { dao.insertCategory(it) }
            persons.forEach { dao.insertPerson(it) }
            wallets.forEach { wallet ->
                val balance = (initialBalances[wallet.id] ?: 0.0).round()
                dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthYear, balance))
            }
        }
    }

    override suspend fun addWallet(wallet: Wallet, initialBalance: Double, monthYear: String) {
        db.withTransaction {
            dao.insertWallet(wallet)
            dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthYear, initialBalance.round()))
        }
    }

    override suspend fun updateWallet(wallet: Wallet) {
        dao.updateWallet(wallet)
    }

    override suspend fun updateWalletConfig(walletId: String, monthYear: String, initialBalance: Double) {
        dao.insertWalletConfig(WalletMonthlyConfig(walletId, monthYear, initialBalance.round()))
    }

    override suspend fun getWalletTransactionCount(walletId: String): Int =
        dao.countTransactionsForWallet(walletId)

    override suspend fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean) {
        db.withTransaction {
            if (alsoDeleteTransactions) {
                dao.deleteTransactionsForWallet(walletId)
            }
            dao.deleteWalletConfigsForWallet(walletId)
            dao.deleteWalletById(walletId)
        }
    }

    private suspend fun recalculateFutureMonths(walletId: String, startMonthStr: String) {
        var currentMonth = YearMonth.parse(startMonthStr)
        val endMonth = YearMonth.now().plusMonths(1)
        while (!currentMonth.isAfter(endMonth)) {
            val currentStr = currentMonth.toString()
            val existingConfig = dao.getConfigForWalletMonth(walletId, currentStr)
            if (existingConfig != null) {
                val recalculatedInitial = rollForwardBalance(walletId, currentStr)
                dao.insertWalletConfig(existingConfig.copy(initialBalance = recalculatedInitial))
            }
            currentMonth = currentMonth.plusMonths(1)
        }
    }

    override suspend fun insertTransaction(transaction: Transaction) {
        db.withTransaction {
            val original = dao.getTransactionById(transaction.id)
            
            // Recompute the correct monthYear tag from transaction's timestamp dynamically
            val correctMonthYear = Instant.ofEpochMilli(transaction.dateTimestamp)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .format(DateTimeFormatter.ofPattern("yyyy-MM"))
            
            val finalTransaction = transaction.copy(monthYear = correctMonthYear)
            dao.insertTransaction(finalTransaction)

            // Cascade roll-forwards for any historical updates
            if (original != null) {
                val oldestMonth = if (original.monthYear < finalTransaction.monthYear) original.monthYear else finalTransaction.monthYear
                recalculateFutureMonths(original.walletId, oldestMonth)
                if (original.walletId != finalTransaction.walletId) {
                    recalculateFutureMonths(finalTransaction.walletId, oldestMonth)
                }
            } else {
                recalculateFutureMonths(finalTransaction.walletId, correctMonthYear)
            }
        }
    }

    override suspend fun deleteTransaction(transactionId: String) {
        db.withTransaction {
            val original = dao.getTransactionById(transactionId)
            if (original != null) {
                dao.deleteTransactionById(transactionId)
                recalculateFutureMonths(original.walletId, original.monthYear)
            }
        }
    }

    override suspend fun addCategory(category: Category) {
        dao.insertCategory(category)
    }

    override suspend fun updateCategory(category: Category) {
        dao.updateCategory(category)
    }

    override suspend fun deleteCategory(categoryId: String) {
        db.withTransaction {
            dao.deleteBudgetsByCategory(categoryId)
            dao.deleteCategoryById(categoryId)
        }
    }

    override suspend fun addPerson(person: Person) {
        dao.insertPerson(person)
    }

    override suspend fun deletePerson(personId: String) {
        dao.deletePersonById(personId)
    }

    override suspend fun addSavingGoal(goal: SavingGoal) {
        dao.insertSavingGoal(goal)
    }

    override suspend fun updateSavingGoal(goal: SavingGoal) {
        dao.updateSavingGoal(goal)
    }

    override suspend fun deleteSavingGoal(goalId: String) {
        dao.deleteSavingGoalById(goalId)
    }

    override suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double) {
        dao.insertBudget(CategoryBudget(categoryId, monthYear, amount.round()))
    }
}
