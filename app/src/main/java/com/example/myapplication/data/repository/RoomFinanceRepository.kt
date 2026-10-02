package com.example.myapplication.data.repository

import androidx.room.withTransaction
import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.local.FinanceDao
import com.example.myapplication.data.model.*
import com.example.myapplication.util.DbStats
import com.example.myapplication.util.round
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(FlowPreview::class)
class RoomFinanceRepository(
    private val db: AppDatabase
) : FinanceRepository {

    private val dao: FinanceDao = db.financeDao()

    override fun getAllLoanTransactions(): Flow<List<Transaction>> = dao.getAllLoanTransactions()

    override fun getSavingPots(): Flow<List<SavingPot>> = dao.getAllSavingPots()
    override fun getSavingEntries(): Flow<List<SavingEntry>> = dao.getAllSavingEntries()
    override fun getSavingEntriesForPot(potId: String): Flow<List<SavingEntry>> = dao.getSavingEntriesForPot(potId)
    override suspend fun saveSavingPot(pot: SavingPot) = dao.insertSavingPot(pot)
    override suspend fun deleteSavingPot(potId: String) = dao.deleteSavingPotById(potId)
    override suspend fun addSavingEntry(entry: SavingEntry) = dao.insertSavingEntry(entry)
    override suspend fun addSavingEntries(entries: List<SavingEntry>) = dao.insertSavingEntries(entries)
    override suspend fun deleteSavingEntry(entryId: String) = dao.deleteSavingEntryById(entryId)
    override suspend fun getSavingEntriesForTransaction(transactionId: String) = dao.getSavingEntriesForTransaction(transactionId)
    override suspend fun deleteSavingEntriesForTransaction(transactionId: String) = dao.deleteSavingEntriesForTransaction(transactionId)
    override suspend fun getSavingPotBalance(potId: String): Double = dao.getSavingPotBalance(potId)
    override suspend fun getSavingPotsForWallet(walletId: String): List<SavingPot> = dao.getSavingPotsForWallet(walletId)
    override suspend fun setWalletSavings(walletId: String, isSavings: Boolean) = dao.setWalletSavings(walletId, isSavings)
    override fun legacySavingRowCount(): Flow<Int> = dao.countLegacySavingRows()

    override suspend fun startFreshSavings() {
        db.withTransaction {
            dao.clearTransactionGoalLinks()
            dao.clearSavingCategoryBudgets()
            dao.clearMonthlySavingTargets()
            dao.clearSavingGoals()
            dao.clearSavingCategories()
        }
    }

    override suspend fun readBackup(currencyCode: String): BackupBundle = db.withTransaction {
        BackupBundle(
            currencyCode = currencyCode,
            wallets = dao.snapshotWallets(),
            walletConfigs = dao.snapshotWalletConfigs(),
            transactions = dao.snapshotTransactions(),
            categories = dao.snapshotCategories(),
            subcategories = dao.snapshotSubcategories(),
            persons = dao.snapshotPersons(),
            savingGoals = dao.snapshotSavingGoals(),
            categoryBudgets = dao.snapshotCategoryBudgets(),
            subcategoryBudgets = dao.snapshotSubcategoryBudgets(),
            monthlySavingTargets = dao.snapshotMonthlySavingTargets(),
            savingCategories = dao.snapshotSavingCategories(),
            savingCategoryBudgets = dao.snapshotSavingCategoryBudgets(),
            savingPots = dao.snapshotSavingPots(),
            savingEntries = dao.snapshotSavingEntries()
        )
    }

    override suspend fun restoreBackup(bundle: BackupBundle) {
        db.withTransaction {
            // Children first, parents last, so foreign keys are never violated.
            dao.clearSavingEntries()
            dao.clearSavingPots()
            dao.clearTransactions()
            dao.clearWalletConfigs()
            dao.clearCategoryBudgets()
            dao.clearSubcategoryBudgets()
            dao.clearMonthlySavingTargets()
            dao.clearSavingCategoryBudgets()
            dao.clearSavingGoals()
            dao.clearSavingCategories()
            dao.clearSubcategories()
            dao.clearCategories()
            dao.clearPersons()
            dao.clearWallets()

            bundle.wallets.forEach { dao.insertWallet(it) }
            bundle.categories.forEach { dao.insertCategory(it) }
            bundle.subcategories.forEach { dao.insertSubcategory(it) }
            bundle.persons.forEach { dao.insertPerson(it) }
            bundle.savingCategories.forEach { dao.insertSavingCategory(it) }
            bundle.savingGoals.forEach { dao.insertSavingGoal(it) }
            bundle.savingPots.forEach { dao.insertSavingPot(it) }
            bundle.savingEntries.forEach { dao.insertSavingEntry(it) }
            bundle.walletConfigs.forEach { dao.insertWalletConfig(it) }
            bundle.transactions.forEach { dao.insertTransaction(it) }
            bundle.categoryBudgets.forEach { dao.insertBudget(it) }
            bundle.subcategoryBudgets.forEach { dao.insertSubcategoryBudget(it) }
            bundle.monthlySavingTargets.forEach { dao.insertMonthlySavingTarget(it) }
            bundle.savingCategoryBudgets.forEach { dao.insertSavingCategoryBudget(it) }
        }
    }

    override fun getRecentCategoryIds(type: TransactionType, cutoff: Long, limit: Int): Flow<List<String>> =
        dao.getRecentCategoryIds(type, cutoff, limit)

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

            // Savings no longer leak into expense categories/budgets: the pots model keeps them separate.
            val combinedSubcategories = subcategories
            val combinedSubBudgets = subBudgets.associate { it.subCategoryId to it.budgetAmount }
            val combinedSubPercentages = subBudgets.associate { it.subCategoryId to it.percentage }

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
            // One save invalidates several tables at once, which makes the combined flow emit more
            // than once in quick succession (briefly mixing new transactions with old balances).
            // Coalesce those into a single UI update.
            .debounce(40)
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
            // Deleting a wallet's transfers changes the *other* wallet's balance too.
            val partnerRecalc = if (alsoDeleteTransactions) {
                val removed = dao.getWalletTransactionsForRange(walletId, "0000-00", "9999-99")
                dao.deleteSavingEntriesForWalletTransactions(walletId)
                dao.deleteTransactionsForWallet(walletId)
                recalculationStartMonths(removed.map { it to null }) - walletId
            } else emptyMap()
            dao.deleteSavingPotsForWallet(walletId)
            dao.deleteWalletConfigsForWallet(walletId)
            dao.deleteWalletById(walletId)
            recalculateAll(partnerRecalc)
        }
    }

    /**
     * Recomputes the opening balance of every month from [startMonthStr] onward for one wallet.
     *
     * Months before the changed month cannot be affected, so nothing earlier is touched. The chain
     * is carried forward in memory from one query for the wallet's transactions, and only months
     * whose value actually changed are written (each write invalidates every observed table).
     * The wallet's anchor (creation) month keeps its stored opening balance - it is the user's
     * starting point, not a derived value.
     */
    private suspend fun recalculateChain(walletId: String, startMonthStr: String) {
        val wallet = dao.getWalletById(walletId) ?: return
        val anchor = YearMonth.parse(monthOf(wallet.creationTimestamp))
        val start = YearMonth.parse(startMonthStr)
        val nextMonth = YearMonth.now().plusMonths(1)
        val latestInDb = dao.getLatestConfigMonth(walletId)?.let { YearMonth.parse(it) }
        val end = if (latestInDb != null && latestInDb > nextMonth) latestInDb else nextMonth

        // 1. Backdated transaction before the wallet existed: derive earlier months backwards.
        if (start < anchor) {
            val anchorInitial = dao.getConfigForWalletMonth(walletId, anchor.toString())?.initialBalance ?: 0.0
            val txs = dao.getWalletTransactionsForRange(walletId, start.toString(), anchor.minusMonths(1).toString())
            val computed = backwardOpeningBalances(walletId, anchor, anchorInitial, txs, start)
            writeChangedConfigs(walletId, computed)
        }

        // 2. Everything after the anchor month, from the changed month on.
        val forwardFrom = if (start > anchor) start else anchor.plusMonths(1)
        if (forwardFrom > end) return
        val base = dao.getLatestConfigBefore(walletId, forwardFrom.toString())
        val baseMonth = base?.let { YearMonth.parse(it.monthYear) } ?: anchor
        val baseInitial = base?.initialBalance
            ?: (dao.getConfigForWalletMonth(walletId, anchor.toString())?.initialBalance ?: 0.0)
        val txs = dao.getWalletTransactionsForRange(walletId, baseMonth.toString(), end.toString())
        val computed = forwardOpeningBalances(walletId, baseMonth, baseInitial, txs, end)
            .filterKeys { it >= forwardFrom }
        writeChangedConfigs(walletId, computed)
    }

    private suspend fun writeChangedConfigs(walletId: String, computed: Map<YearMonth, Double>) {
        if (computed.isEmpty()) return
        val earliest = computed.keys.min().toString()
        val existing = dao.getConfigsForWalletFrom(walletId, earliest).associateBy { it.monthYear }
        for ((month, balance) in computed) {
            val key = month.toString()
            val current = existing[key]
            if (current == null || current.initialBalance != balance) {
                dao.insertWalletConfig(WalletMonthlyConfig(walletId, key, balance))
            }
        }
    }

    private fun monthOf(timestamp: Long): String = Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy-MM"))

    private suspend fun recalculateAll(startMonths: Map<String, String>) {
        for ((walletId, month) in startMonths) recalculateChain(walletId, month)
    }

    override suspend fun insertTransaction(transaction: Transaction) = insertTransactions(listOf(transaction))

    override suspend fun insertTransactions(transactions: List<Transaction>) {
        val statementsBefore = DbStats.statements.get()
        val startedAt = System.nanoTime()
        try {
            insertTransactionsInternal(transactions)
        } finally {
            if (DbStats.enabled) {
                android.util.Log.d(
                    "DbStats",
                    "insertTransactions(n=${transactions.size}): ${DbStats.statements.get() - statementsBefore} statements, " +
                        "${(System.nanoTime() - startedAt) / 1_000_000} ms"
                )
            }
        }
    }

    override suspend fun insertTransactionsWithEntries(transactions: List<Transaction>, entries: Map<String, List<SavingEntry>>) {
        db.withTransaction {
            insertTransactionsInternal(transactions)
            for (tx in transactions) {
                dao.deleteSavingEntriesForTransaction(tx.id)
                entries[tx.id]?.takeIf { it.isNotEmpty() }?.let { dao.insertSavingEntries(it) }
            }
        }
    }

    private suspend fun insertTransactionsInternal(transactions: List<Transaction>) {
        db.withTransaction {
            val changes = mutableListOf<Pair<Transaction?, Transaction?>>()
            for (transaction in transactions) {
                // Recompute the monthYear tag from the timestamp so it can never drift.
                val final = transaction.copy(monthYear = monthOf(transaction.dateTimestamp))
                val original = dao.getTransactionById(final.id)
                dao.insertTransaction(final)
                changes.add(original to final)
            }
            recalculateAll(recalculationStartMonths(changes))
        }
    }

    override suspend fun getTransactionById(transactionId: String): Transaction? = dao.getTransactionById(transactionId)

    override suspend fun deleteTransaction(transactionId: String) = deleteTransactions(listOf(transactionId))

    override suspend fun deleteTransactions(transactionIds: List<String>) {
        db.withTransaction {
            val changes = mutableListOf<Pair<Transaction?, Transaction?>>()
            for (id in transactionIds) {
                val original = dao.getTransactionById(id) ?: continue
                dao.deleteSavingEntriesForTransaction(id)
                dao.deleteTransactionById(id)
                changes.add(original to null)
            }
            recalculateAll(recalculationStartMonths(changes))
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
