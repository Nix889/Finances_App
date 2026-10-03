package com.example.myapplication.data.repository

import androidx.room.withTransaction
import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.backup.normalized
import com.example.myapplication.data.backup.normalizeLegacyTransfer
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.balance.WalletMonthDelta
import com.example.myapplication.data.balance.balanceGaps
import com.example.myapplication.data.balance.gapsEntering
import com.example.myapplication.data.balance.openingBalances
import com.example.myapplication.data.balance.signedEffect
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.local.FinanceDao
import com.example.myapplication.data.model.*
import com.example.myapplication.data.stats.ConceptTotal
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodBudgets
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.StatRow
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

    override fun getRecurringRules(): Flow<List<RecurringRule>> = dao.getRecurringRules()
    override fun getRecurringOccurrences(): Flow<List<RecurringOccurrence>> = dao.getRecurringOccurrences()
    override suspend fun getRecurringRule(ruleId: String): RecurringRule? = dao.getRecurringRule(ruleId)
    override suspend fun saveRecurringRule(rule: RecurringRule) = dao.insertRecurringRule(rule)
    override suspend fun saveOccurrence(occurrence: RecurringOccurrence) = dao.insertRecurringOccurrence(occurrence)
    override suspend fun clearOccurrence(ruleId: String, monthYear: String) = dao.deleteRecurringOccurrence(ruleId, monthYear)

    override suspend fun deleteRecurringRule(ruleId: String) {
        db.withTransaction {
            dao.deleteOccurrencesForRule(ruleId)
            dao.deleteRecurringRule(ruleId)
        }
    }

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
            savingEntries = dao.snapshotSavingEntries(),
            recurringRules = dao.snapshotRecurringRules(),
            recurringOccurrences = dao.snapshotRecurringOccurrences()
        )
    }

    override suspend fun restoreBackup(rawBundle: BackupBundle) {
        val bundle = rawBundle.normalized()
        db.withTransaction {
            // Children first, parents last, so foreign keys are never violated.
            dao.clearRecurringOccurrences()
            dao.clearRecurringRules()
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
            bundle.recurringRules.forEach { dao.insertRecurringRule(it) }
            bundle.recurringOccurrences.forEach { dao.insertRecurringOccurrence(it) }
            bundle.walletConfigs.forEach { dao.insertWalletConfig(it) }
            bundle.transactions.forEach { dao.insertTransaction(it.normalizeLegacyTransfer()) }
            bundle.categoryBudgets.forEach { dao.insertBudget(it) }
            bundle.subcategoryBudgets.forEach { dao.insertSubcategoryBudget(it) }
            bundle.monthlySavingTargets.forEach { dao.insertMonthlySavingTarget(it) }
            bundle.savingCategoryBudgets.forEach { dao.insertSavingCategoryBudget(it) }
        }
    }

    override fun getBalanceTimeline(): Flow<BalanceTimeline> =
        combine(dao.getAllWalletConfigs(), dao.getWalletMonthDeltas()) { checkpoints, deltas ->
            BalanceTimeline(checkpoints, deltas.map { it.copy(delta = it.delta.round()) })
        }

    override fun getRecentCategoryIds(type: TransactionType, cutoff: Long, limit: Int): Flow<List<String>> =
        dao.getRecentCategoryIds(type, cutoff, limit)

    override fun getMonthlyData(monthYear: String): Flow<MonthlyData> {
        return combine(
            dao.getAllWallets(),
            dao.getAllWalletConfigs(),
            dao.getTransactionsByMonth(monthYear),
            dao.getAllCategories(),
            dao.getAllSubcategories(),
            dao.getAllPersons(),
            dao.getBudgetsByMonth(monthYear),
            dao.getSubcategoryBudgetsByMonth(monthYear),
            dao.getWalletMonthDeltas()
        ) { flows: Array<Any> ->
            val wallets = flows[0] as List<Wallet>

            val transactions = flows[2] as List<Transaction>
            val categories = flows[3] as List<Category>
            val subcategories = flows[4] as List<Subcategory>
            val persons = flows[5] as List<Person>
            val budgets = flows[6] as List<CategoryBudget>
            val subBudgets = flows[7] as List<SubcategoryBudget>
            val checkpoints = flows[1] as List<WalletMonthlyConfig>
            val deltas = flows[8] as List<WalletMonthDelta>
            val month = YearMonth.parse(monthYear)

            // Savings no longer leak into expense categories/budgets: the pots model keeps them separate.
            val combinedSubcategories = subcategories
            val combinedSubBudgets = subBudgets.associate { it.subCategoryId to it.budgetAmount }
            val combinedSubPercentages = subBudgets.associate { it.subCategoryId to it.percentage }

            MonthlyData(
                monthYear = monthYear,
                wallets = wallets,
                walletConfigs = openingBalances(wallets, checkpoints, deltas, month),
                walletGaps = gapsEntering(balanceGaps(checkpoints, deltas), month),
                transactions = transactions,
                categories = categories,
                subcategories = combinedSubcategories,
                persons = persons,
                categoryBudgets = budgets.associate { it.categoryId to it.budgetAmount },
                subcategoryBudgets = combinedSubBudgets,
                subcategoryBudgetPercentages = combinedSubPercentages
            )
        }
            // One save invalidates several tables at once, which makes the combined flow emit more
            // than once in quick succession (briefly mixing new transactions with old balances).
            // Coalesce those into a single UI update.
            .debounce(40)
    }

    override suspend fun saveMonthlyData(monthlyData: MonthlyData) {
        db.withTransaction {
            val existingWalletIds = dao.getAllWallets().first().map { it.id }.toSet()
            val transactions = monthlyData.transactions.map {
                (if (it.monthYear.isEmpty()) it.copy(monthYear = monthlyData.monthYear) else it).normalizeLegacyTransfer()
            }

            dao.deleteTransactionsByMonth(monthlyData.monthYear)
            dao.deleteBudgetsByMonth(monthlyData.monthYear)
            dao.deleteSubcategoryBudgetsByMonth(monthlyData.monthYear)

            monthlyData.wallets.forEach { dao.insertWallet(it) }

            // Balance checkpoints are only written for wallets that did not exist yet: an existing
            // wallet keeps its own checkpoints and the imported month's transactions simply merge in.
            val newWallets = monthlyData.wallets.filter { it.id !in existingWalletIds }
            if (monthlyData.walletConfigs.isEmpty() && newWallets.any { it.legacyBalance != 0.0 }) {
                // Pre-Room exports stored a running "balance" on the wallet itself instead of an
                // opening balance. Reconstruct this month's opening from it minus the month's own
                // net effect so the imported data lands on the right number.
                newWallets.forEach { wallet ->
                    val delta = transactions.sumOf { signedEffect(it, wallet.id) }
                    dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthlyData.monthYear, (wallet.legacyBalance - delta).round()))
                }
            } else {
                val newIds = newWallets.map { it.id }.toSet()
                monthlyData.walletConfigs.filter { it.walletId in newIds }.forEach { dao.insertWalletConfig(it) }
            }

            monthlyData.categories.forEach { dao.insertCategory(it) }
            monthlyData.subcategories.forEach { dao.insertSubcategory(it) }
            monthlyData.persons.forEach { dao.insertPerson(it) }
            monthlyData.categoryBudgets.forEach { (catId, amount) ->
                dao.insertBudget(CategoryBudget(catId, monthlyData.monthYear, amount.round()))
            }
            monthlyData.subcategoryBudgets.forEach { (subCatId, amount) ->
                dao.insertSubcategoryBudget(SubcategoryBudget(subCatId, monthlyData.monthYear, amount.round()))
            }
            transactions.forEach { dao.insertTransaction(it) }
        }
    }

    override fun getBudgets(period: Period): Flow<PeriodBudgets> {
        val months = period.months()
        val first = months.first().toString()
        val last = months.last().toString()
        return combine(dao.getBudgetsForRange(first, last), dao.getSubcategoryBudgetsForRange(first, last)) { categories, subs ->
            PeriodBudgets(categories, subs)
        }
    }

    override fun getTransactionsForPeriod(period: Period, filter: PeriodFilter): Flow<List<Transaction>> {
        val (start, end) = period.bounds()
        return dao.getTransactionsForPeriod(
            start, end, filter.categoryId, filter.subCategoryId, if (filter.withoutSubcategory) 1 else 0, filter.type, filter.walletId
        )
    }

    override fun getStatRows(period: Period): Flow<List<StatRow>> {
        val (start, end) = period.bounds()
        return dao.getStatRows(start, end).map { rows -> rows.map { it.copy(total = it.total.round()) } }
    }

    override fun getTopConcepts(period: Period, limit: Int): Flow<List<ConceptTotal>> {
        val (start, end) = period.bounds()
        return dao.getTopConcepts(start, end, limit).map { rows -> rows.map { it.copy(total = it.total.round()) } }
    }

    override suspend fun seedInitialData(
        wallets: List<Wallet>,
        categories: List<Category>,
        persons: List<Person>,
        initialBalances: Map<String, Double>
    ) {
        db.withTransaction {
            wallets.forEach { dao.insertWallet(it) }
            categories.forEach { dao.insertCategory(it) }
            persons.forEach { dao.insertPerson(it) }
            wallets.forEach { wallet ->
                val balance = (initialBalances[wallet.id] ?: 0.0).round()
                dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthOf(wallet.creationTimestamp), balance))
            }
        }
    }

    /** The entered balance is the wallet's first checkpoint, anchored to the month it is created in. */
    override suspend fun addWallet(wallet: Wallet, initialBalance: Double) {
        db.withTransaction {
            dao.insertWallet(wallet)
            dao.insertWalletConfig(WalletMonthlyConfig(wallet.id, monthOf(wallet.creationTimestamp), initialBalance.round()))
        }
    }

    override suspend fun updateWallet(wallet: Wallet) {
        dao.updateWallet(wallet)
    }

    override suspend fun setBalanceCheckpoint(walletId: String, monthYear: String, balance: Double) {
        dao.insertWalletConfig(WalletMonthlyConfig(walletId, monthYear, balance.round()))
    }

    override suspend fun removeBalanceCheckpoint(walletId: String, monthYear: String): Boolean {
        return db.withTransaction {
            if (dao.countWalletConfigs(walletId) <= 1) {
                false
            } else {
                dao.deleteWalletConfig(walletId, monthYear)
                true
            }
        }
    }

    override suspend fun getWalletTransactionCount(walletId: String): Int =
        dao.countTransactionsForWallet(walletId)

    override suspend fun deleteWallet(walletId: String, alsoDeleteTransactions: Boolean) {
        db.withTransaction {
            if (alsoDeleteTransactions) {
                dao.deleteSavingEntriesForWalletTransactions(walletId)
                dao.deleteTransactionsForWallet(walletId)
            }
            dao.getRecurringRuleIdsForWallet(walletId).forEach { ruleId ->
                dao.deleteOccurrencesForRule(ruleId)
                dao.deleteRecurringRule(ruleId)
            }
            dao.deleteSavingPotsForWallet(walletId)
            dao.deleteWalletConfigsForWallet(walletId)
            dao.deleteWalletById(walletId)
        }
    }

    private fun monthOf(timestamp: Long): String = Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy-MM"))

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
            for (transaction in transactions) {
                // Recompute the monthYear tag from the timestamp so it can never drift.
                dao.insertTransaction(transaction.copy(monthYear = monthOf(transaction.dateTimestamp)))
            }
        }
    }

    override suspend fun getTransactionById(transactionId: String): Transaction? = dao.getTransactionById(transactionId)

    override suspend fun deleteTransaction(transactionId: String) = deleteTransactions(listOf(transactionId))

    override suspend fun deleteTransactions(transactionIds: List<String>) {
        db.withTransaction {
            for (id in transactionIds) {
                dao.deleteSavingEntriesForTransaction(id)
                dao.deleteTransactionById(id)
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

    override suspend fun updateCategoryBudget(categoryId: String, monthYear: String, amount: Double) {
        dao.insertBudget(CategoryBudget(categoryId, monthYear, amount.round()))
    }

    override suspend fun updateSubcategoryBudget(subCategoryId: String, monthYear: String, amount: Double, percentage: Double?) {
        dao.insertSubcategoryBudget(SubcategoryBudget(subCategoryId, monthYear, amount.round(), percentage))
    }

    override suspend fun copyBudgetsFromPreviousMonth(fromMonthYear: String, toMonthYear: String) {
        db.withTransaction {
            val prevSubBudgets = dao.getSubcategoryBudgetsListByMonth(fromMonthYear)
            prevSubBudgets.forEach { prev ->
                dao.insertSubcategoryBudget(SubcategoryBudget(prev.subCategoryId, toMonthYear, prev.budgetAmount, prev.percentage))
            }
        }
    }
}
