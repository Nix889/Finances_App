package com.example.myapplication.data.repository

import androidx.room.withTransaction
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.local.FinanceDao
import com.example.myapplication.data.model.*
import com.example.myapplication.util.round
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.LocalDate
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
            dao.getAllSubcategories(),
            dao.getAllPersons(),
            dao.getAllSavingGoals(),
            dao.getBudgetsByMonth(monthYear),
            dao.getSubcategoryBudgetsByMonth(monthYear),
            dao.getMonthlySavingTargetsByMonth(monthYear),
            dao.getAllSavingCategories(),
            dao.getSavingCategoryBudgetsByMonth(monthYear)
        ) { flows: Array<Any> ->
            val wallets = flows[0] as List<Wallet>
            val configs = flows[1] as List<WalletMonthlyConfig>
            val transactions = flows[2] as List<Transaction>
            val categories = flows[3] as List<Category>
            val subcategories = flows[4] as List<Subcategory>
            val persons = flows[5] as List<Person>
            val savingGoals = flows[6] as List<SavingGoal>
            val budgets = flows[7] as List<CategoryBudget>
            val subBudgets = flows[8] as List<SubcategoryBudget>
            val savingTargets = flows[9] as List<MonthlySavingTarget>
            val savingCategories = flows[10] as List<SavingCategory>
            val savingCategoryBudgets = flows[11] as List<SavingCategoryBudget>

            val mappedSavingSubcategories = savingCategories.map { sc ->
                Subcategory(
                    id = sc.id,
                    categoryId = "cat_savings_system",
                    name = sc.name,
                    iconName = sc.iconName
                )
            }
            val combinedSubcategories = subcategories + mappedSavingSubcategories

            val combinedSubBudgets = subBudgets.associate { it.subCategoryId to it.budgetAmount } +
                savingCategoryBudgets.associate { it.savingCategoryId to it.budgetAmount }
            val combinedSubPercentages = subBudgets.associate { it.subCategoryId to it.percentage } +
                savingCategoryBudgets.associate { it.savingCategoryId to it.percentage }

            MonthlyData(
                monthYear = monthYear,
                wallets = wallets,
                walletConfigs = configs,
                transactions = transactions,
                categories = categories,
                subcategories = combinedSubcategories,
                persons = persons,
                categoryBudgets = budgets.associate { it.categoryId to it.budgetAmount },
                subcategoryBudgets = combinedSubBudgets,
                subcategoryBudgetPercentages = combinedSubPercentages,
                savingGoals = savingGoals,
                monthlySavingTargets = savingTargets.associate { it.goalId to it.targetAmount },
                savingCategories = savingCategories,
                savingCategoryBudgets = savingCategoryBudgets.associate { it.savingCategoryId to it.budgetAmount },
                savingCategoryBudgetPercentages = savingCategoryBudgets.associate { it.savingCategoryId to it.percentage }
            )
        }
    }

    override suspend fun ensureMonthSeeded(monthYear: String) {
        val wallets = dao.getAllWallets().first()
        db.withTransaction {
            wallets.forEach { wallet ->
                val existing = dao.getConfigForWalletMonth(wallet.id, monthYear)
                if (existing == null) {
                    val seeded = calculateInitialBalance(wallet.id, monthYear)
                    dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthYear, seeded))
                }
            }
        }
        reconcileGeneralSubcategories()
    }

    private suspend fun calculateInitialBalance(walletId: String, monthYear: String): Double {
        val wallet = dao.getWalletById(walletId) ?: return 0.0
        val anchorTimestamp = wallet.creationTimestamp
        val anchorMonthStr = Instant.ofEpochMilli(anchorTimestamp)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ofPattern("yyyy-MM"))
        
        val targetYearMonth = YearMonth.parse(monthYear)
        val anchorYearMonth = YearMonth.parse(anchorMonthStr)
        
        return when {
            targetYearMonth > anchorYearMonth -> {
                val previous = dao.getLatestConfigBefore(walletId, monthYear)
                if (previous != null) {
                    val rangeEnd = targetYearMonth.minusMonths(1).toString()
                    val txs = dao.getWalletTransactionsForRange(walletId, previous.monthYear, rangeEnd)
                    applyDelta(previous.initialBalance, walletId, txs)
                } else {
                    val txs = dao.getWalletTransactionsForRange(walletId, anchorMonthStr, targetYearMonth.minusMonths(1).toString())
                    val anchorConfig = dao.getConfigForWalletMonth(walletId, anchorMonthStr)
                    applyDelta(anchorConfig?.initialBalance ?: 0.0, walletId, txs)
                }
            }
            targetYearMonth == anchorYearMonth -> {
                val anchorConfig = dao.getConfigForWalletMonth(walletId, anchorMonthStr)
                val anchorInitial = anchorConfig?.initialBalance ?: 0.0
                val monthTxs = dao.getWalletTransactionsForRange(walletId, anchorMonthStr, anchorMonthStr)
                val preAnchorTxs = monthTxs.filter { it.dateTimestamp < anchorTimestamp }
                applyDeltaInverse(anchorInitial, walletId, preAnchorTxs)
            }
            else -> {
                val next = dao.getLatestConfigAfter(walletId, monthYear) 
                    ?: dao.getConfigForWalletMonth(walletId, anchorMonthStr)
                    ?: return 0.0
                val rangeEnd = YearMonth.parse(next.monthYear).minusMonths(1).toString()
                val txs = dao.getWalletTransactionsForRange(walletId, monthYear, rangeEnd)
                applyDeltaInverse(next.initialBalance, walletId, txs)
            }
        }
    }

    private fun applyDeltaInverse(baseBalance: Double, walletId: String, transactions: List<Transaction>): Double {
        var current = baseBalance
        transactions.forEach { tx ->
            if (tx.walletId == walletId || (tx.type == TransactionType.TRANSFER && tx.categoryId == walletId)) {
                when (tx.type) {
                    TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> current -= tx.amount
                    TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> current += tx.amount
                    TransactionType.TRANSFER -> {
                        if (tx.walletId == walletId) current += tx.amount
                        if (tx.categoryId == walletId) current -= tx.amount
                    }
                }
            }
        }
        return current.round()
    }


    private fun applyDelta(initial: Double, walletId: String, transactions: List<Transaction>): Double {
        var current = initial
        transactions.forEach { tx ->
            if (tx.walletId == walletId || (tx.type == TransactionType.TRANSFER && tx.categoryId == walletId)) {
                when (tx.type) {
                    TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> current += tx.amount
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
            dao.deleteSubcategoryBudgetsByMonth(monthlyData.monthYear)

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
            monthlyData.subcategories.forEach { dao.insertSubcategory(it) }
            monthlyData.persons.forEach { dao.insertPerson(it) }
            monthlyData.savingGoals.forEach { dao.insertSavingGoal(it) }
            monthlyData.categoryBudgets.forEach { (catId, amount) ->
                dao.insertBudget(CategoryBudget(catId, monthlyData.monthYear, amount.round()))
            }
            monthlyData.subcategoryBudgets.forEach { (subCatId, amount) ->
                dao.insertSubcategoryBudget(SubcategoryBudget(subCatId, monthlyData.monthYear, amount.round()))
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
                    TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> delta += tx.amount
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

    private suspend fun recalculateChain(walletId: String, startMonthStr: String) {
        val oldestInDb = dao.getOldestConfigMonth(walletId)
        val latestInDb = dao.getLatestConfigMonth(walletId)
        
        val startMonth = YearMonth.parse(startMonthStr)
        val boundaryStart = oldestInDb?.let { YearMonth.parse(it) } ?: startMonth
        val boundaryEnd = latestInDb?.let { YearMonth.parse(it) } ?: YearMonth.now()
        
        val actualStart = if (startMonth < boundaryStart) startMonth else boundaryStart
        val actualEnd = if (YearMonth.now().plusMonths(1) > boundaryEnd) YearMonth.now().plusMonths(1) else boundaryEnd
        
        var current = actualStart
        while (!current.isAfter(actualEnd)) {
            val currentStr = current.toString()
            val recalculatedInitial = calculateInitialBalance(walletId, currentStr)
            dao.insertWalletConfig(WalletMonthlyConfig(walletId, currentStr, recalculatedInitial))
            current = current.plusMonths(1)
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
                recalculateChain(original.walletId, oldestMonth)
                if (original.walletId != finalTransaction.walletId) {
                    recalculateChain(finalTransaction.walletId, oldestMonth)
                }
            } else {
                recalculateChain(finalTransaction.walletId, correctMonthYear)
            }
        }
    }

    override suspend fun insertTransactions(transactions: List<Transaction>) {
        db.withTransaction {
            val affectedWallets = mutableSetOf<String>()
            val affectedMonths = mutableMapOf<String, String>() // walletId -> earliestMonth

            for (transaction in transactions) {
                val correctMonthYear = Instant.ofEpochMilli(transaction.dateTimestamp)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .format(DateTimeFormatter.ofPattern("yyyy-MM"))

                val finalTransaction = transaction.copy(monthYear = correctMonthYear)
                dao.insertTransaction(finalTransaction)

                affectedWallets.add(finalTransaction.walletId)
                if (finalTransaction.type == TransactionType.TRANSFER && finalTransaction.categoryId.isNotBlank()) {
                    affectedWallets.add(finalTransaction.categoryId) // target wallet for transfer
                }
                val currentOldest = affectedMonths[finalTransaction.walletId]
                if (currentOldest == null || correctMonthYear < currentOldest) {
                    affectedMonths[finalTransaction.walletId] = correctMonthYear
                }
            }

            for (walletId in affectedWallets) {
                val oldest = affectedMonths[walletId] ?: LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM"))
                recalculateChain(walletId, oldest)
            }
        }
    }

    override suspend fun deleteTransaction(transactionId: String) {
        db.withTransaction {
            val original = dao.getTransactionById(transactionId)
            if (original != null) {
                dao.deleteTransactionById(transactionId)
                recalculateChain(original.walletId, original.monthYear)
            }
        }
    }

    override suspend fun addCategory(category: Category) {
        db.withTransaction {
            dao.insertCategory(category)
            val generalSub = Subcategory(
                categoryId = category.id,
                name = "General",
                iconName = "Category"
            )
            dao.insertSubcategory(generalSub)
        }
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

    override suspend fun addSubcategory(subcategory: Subcategory) {
        dao.insertSubcategory(subcategory)
    }

    override suspend fun updateSubcategory(subcategory: Subcategory) {
        dao.updateSubcategory(subcategory)
    }

    override suspend fun deleteSubcategory(subCategoryId: String) {
        val subcategories = dao.getAllSubcategories().first()
        val target = subcategories.find { it.id == subCategoryId }
        if (target?.name == "General") {
            // "General" subcategories are required and cannot be deleted
            return
        }
        db.withTransaction {
            dao.deleteBudgetsBySubcategory(subCategoryId)
            dao.clearSubcategoryFromTransactions(subCategoryId)
            dao.deleteSubcategoryById(subCategoryId)
        }
    }

    override suspend fun reconcileGeneralSubcategories() {
        val categories = dao.getAllCategories().first()
        val subcategories = dao.getAllSubcategories().first()
        db.withTransaction {
            categories.forEach { category ->
                val hasGeneral = subcategories.any { it.categoryId == category.id && it.name == "General" }
                if (!hasGeneral) {
                    val generalSub = Subcategory(
                        categoryId = category.id,
                        name = "General",
                        iconName = "Category"
                    )
                    dao.insertSubcategory(generalSub)
                }
            }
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
        db.withTransaction {
            dao.deleteMonthlySavingTargetsByGoal(goalId)
            dao.deleteSavingGoalById(goalId)
        }
    }

    override suspend fun addSavingCategory(savingCategory: SavingCategory) {
        dao.insertSavingCategory(savingCategory)
    }

    override suspend fun updateSavingCategory(savingCategory: SavingCategory) {
        dao.updateSavingCategory(savingCategory)
    }

    override suspend fun deleteSavingCategory(savingCategoryId: String) {
        db.withTransaction {
            dao.deleteBudgetsBySavingCategory(savingCategoryId)
            dao.deleteSavingCategoryById(savingCategoryId)
        }
    }

    override suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double) {
        dao.insertBudget(CategoryBudget(categoryId, monthYear, amount.round()))
    }

    override suspend fun updateSubcategoryBudget(subCategoryId: String, monthYear: String, amount: Double, percentage: Double?) {
        dao.insertSubcategoryBudget(SubcategoryBudget(subCategoryId, monthYear, amount.round(), percentage))
    }

    override suspend fun updateSavingCategoryBudget(savingCategoryId: String, monthYear: String, amount: Double, percentage: Double?) {
        dao.insertSavingCategoryBudget(SavingCategoryBudget(savingCategoryId, monthYear, amount.round(), percentage))
    }

    override suspend fun updateMonthlySavingTarget(goalId: String, monthYear: String, targetAmount: Double) {
        dao.insertMonthlySavingTarget(MonthlySavingTarget(goalId, monthYear, targetAmount.round()))
    }

    override suspend fun copyBudgetsFromPreviousMonth(fromMonthYear: String, toMonthYear: String) {
        db.withTransaction {
            val prevSubBudgets = dao.getSubcategoryBudgetsListByMonth(fromMonthYear)
            prevSubBudgets.forEach { prev ->
                dao.insertSubcategoryBudget(SubcategoryBudget(prev.subCategoryId, toMonthYear, prev.budgetAmount, prev.percentage))
            }
            val prevSavingCatBudgets = dao.getSavingCategoryBudgetsListByMonth(fromMonthYear)
            prevSavingCatBudgets.forEach { prev ->
                dao.insertSavingCategoryBudget(SavingCategoryBudget(prev.savingCategoryId, toMonthYear, prev.budgetAmount, prev.percentage))
            }
            val prevSavingTargets = dao.getMonthlySavingTargetsListByMonth(fromMonthYear)
            prevSavingTargets.forEach { prev ->
                dao.insertMonthlySavingTarget(MonthlySavingTarget(prev.goalId, toMonthYear, prev.targetAmount))
            }
        }
    }
}
