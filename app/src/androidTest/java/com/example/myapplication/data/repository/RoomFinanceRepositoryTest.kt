package com.example.myapplication.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodFilter
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class RoomFinanceRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    private fun millis(y: Int, m: Int, d: Int) =
        LocalDate.of(y, m, d).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val creation = millis(2026, 1, 1)
    private val jan20 = millis(2026, 1, 20)

    private fun wallet(id: String) = Wallet(id, id, "#FF0000", "Wallet", creation, 0.0)

    private fun transfer(id: String, from: String, to: String, amount: Double, ts: Long = jan20) = Transaction(
        id = id, amount = amount, note = "", dateTimestamp = ts, categoryId = "", toWalletId = to, walletId = from,
        type = TransactionType.TRANSFER
    )

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
        repo.addWallet(wallet("A"), 100.0)
        repo.addWallet(wallet("B"), 0.0)
        repo.addWallet(wallet("C"), 0.0)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** Computed opening balance of [month] ("yyyy-MM") for a wallet, as the UI sees it. */
    private suspend fun opening(walletId: String, month: String): Double =
        repo.getMonthlyData(month).first().walletConfigs.single { it.walletId == walletId }.initialBalance

    private suspend fun febInitial(walletId: String): Double =
        opening(walletId, "2026-02")

    @Test
    fun transfer_carriesForwardToBothWallets() = runBlocking {
        repo.insertTransactions(listOf(transfer("t1", "A", "B", 40.0)))
        assertEquals(60.0, febInitial("A"), 0.001)
        assertEquals(40.0, febInitial("B"), 0.001)
    }

    @Test
    fun editingTransferDestination_refreshesOldAndNewDestination() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.insertTransaction(transfer("t1", "A", "C", 40.0))
        assertEquals(0.0, febInitial("B"), 0.001)
        assertEquals(40.0, febInitial("C"), 0.001)
        assertEquals(60.0, febInitial("A"), 0.001)
    }

    @Test
    fun deletingTransfer_refreshesDestination() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.deleteTransaction("t1")
        assertEquals(100.0, febInitial("A"), 0.001)
        assertEquals(0.0, febInitial("B"), 0.001)
    }

    @Test
    fun movingTransactionToLaterMonth_updatesChain() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.insertTransaction(transfer("t1", "A", "B", 40.0, ts = millis(2026, 3, 5)))
        assertEquals(100.0, febInitial("A"), 0.001)
        assertEquals(60.0, opening("A", "2026-04"), 0.001)
    }

    @Test
    fun deletingWalletWithTransfers_refreshesPartnerWallet() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.deleteWallet("B", alsoDeleteTransactions = true)
        assertEquals(100.0, febInitial("A"), 0.001)
    }

    @Test
    fun deleteTransactions_removesAllAndRecalculates() = runBlocking {
        repo.insertTransactions(listOf(transfer("t1", "A", "B", 10.0), transfer("t2", "A", "B", 20.0)))
        repo.deleteTransactions(listOf("t1", "t2"))
        assertEquals(100.0, febInitial("A"), 0.001)
        assertEquals(0.0, febInitial("B"), 0.001)
    }

    @Test
    fun laterCheckpoint_pinsTheBalanceAndShowsAGap() = runBlocking {
        // History explains 100 in March, but the user asserts 999: the balance is pinned and the
        // difference is reported instead of being hidden.
        repo.setBalanceCheckpoint("A", "2026-03", 999.0)
        repo.insertTransaction(transfer("t1", "A", "B", 10.0, ts = millis(2026, 6, 10)))
        assertEquals(100.0, opening("A", "2026-02"), 0.001)
        assertEquals(999.0, opening("A", "2026-03"), 0.0)
        assertEquals(989.0, opening("A", "2026-07"), 0.001)
        assertEquals(899.0, repo.getMonthlyData("2026-03").first().walletGaps["A"]!!, 0.001)
        assertEquals(null, repo.getMonthlyData("2026-04").first().walletGaps["A"])
    }

    @Test
    fun removingTheLastCheckpoint_isRefused() = runBlocking {
        assertEquals(false, repo.removeBalanceCheckpoint("A", "2026-01"))
        repo.setBalanceCheckpoint("A", "2026-03", 5.0)
        assertEquals(true, repo.removeBalanceCheckpoint("A", "2026-03"))
        assertEquals(100.0, opening("A", "2026-05"), 0.001)
    }

    @Test
    fun readingAFarFutureMonth_writesNothing() = runBlocking {
        val before = db.financeDao().snapshotWalletConfigs().size
        repo.getMonthlyData("2040-06").first()
        repo.getMonthlyData("2019-01").first()
        assertEquals(before, db.financeDao().snapshotWalletConfigs().size)
    }

    @Test
    fun backdatedBeforeWalletCreation_isIdempotentAndKeepsAnchor() = runBlocking {
        val income = Transaction(
            id = "i1", amount = 30.0, note = "", dateTimestamp = millis(2025, 12, 15), categoryId = "c",
            walletId = "A", type = TransactionType.INCOME
        )
        repo.insertTransaction(income)
        repo.insertTransaction(income.copy(note = "edited"))
        repo.insertTransaction(income.copy(note = "edited again"))
        assertEquals(100.0, opening("A", "2026-01"), 0.0)
        // opening(Dec) = opening(Jan) - net(Dec) = 100 - 30
        assertEquals(70.0, opening("A", "2025-12"), 0.0)
    }

    @Test
    fun monthlyData_listsTransactionsNewestFirst_regardlessOfInsertOrder() = runBlocking {
        fun income(id: String, ts: Long) = Transaction(
            id = id, amount = 1.0, note = "", dateTimestamp = ts, categoryId = "c",
            walletId = "A", type = TransactionType.INCOME
        )
        // Inserted out of date order: a back-dated entry arrives last.
        repo.insertTransaction(income("mid", millis(2026, 1, 20)))
        repo.insertTransaction(income("newest", millis(2026, 1, 28)))
        repo.insertTransaction(income("backdated", millis(2026, 1, 5)))

        val ids = repo.getMonthlyData("2026-01").first().transactions.map { it.id }
        assertEquals(listOf("newest", "mid", "backdated"), ids)
    }

    private fun expense(id: String, ts: Long, amount: Double, category: String = "food", concept: String = "") = Transaction(
        id = id, amount = amount, note = "", dateTimestamp = ts, categoryId = category,
        walletId = "A", type = TransactionType.EXPENSE, concept = concept
    )

    @Test
    fun statRows_includeTheFirstInstantAndExcludeTheNextPeriodStart() = runBlocking {
        repo.insertTransaction(expense("startOfJan", millis(2026, 1, 1), 10.0))
        repo.insertTransaction(expense("lastJan", millis(2026, 1, 31) + 86_399_000L, 20.0))
        repo.insertTransaction(expense("startOfFeb", millis(2026, 2, 1), 40.0))

        val rows = repo.getStatRows(Period.Month(YearMonth.of(2026, 1))).first()
        assertEquals(30.0, rows.sumOf { it.total }, 0.001)
        assertEquals(2, rows.sumOf { it.count })
    }

    @Test
    fun statRows_groupByMonthTypeAndCategory() = runBlocking {
        repo.insertTransaction(expense("a", millis(2026, 1, 5), 10.0, category = "food"))
        repo.insertTransaction(expense("b", millis(2026, 1, 6), 5.0, category = "food"))
        repo.insertTransaction(expense("c", millis(2026, 1, 7), 7.0, category = "fun"))
        repo.insertTransaction(expense("d", millis(2026, 2, 7), 9.0, category = "food"))

        val rows = repo.getStatRows(Period.MonthRange(YearMonth.of(2026, 1), YearMonth.of(2026, 2))).first()
        assertEquals(3, rows.size)
        assertEquals(15.0, rows.single { it.monthYear == "2026-01" && it.categoryId == "food" }.total, 0.001)
        assertEquals(9.0, rows.single { it.monthYear == "2026-02" }.total, 0.001)
    }

    @Test
    fun topConcepts_groupCaseInsensitivelySkipBlanksAndSortBiggestFirst() = runBlocking {
        repo.insertTransaction(expense("a", millis(2026, 1, 5), 10.0, concept = "Netflix"))
        repo.insertTransaction(expense("b", millis(2026, 1, 6), 12.0, concept = " netflix "))
        repo.insertTransaction(expense("c", millis(2026, 1, 7), 50.0, concept = "Rent"))
        repo.insertTransaction(expense("d", millis(2026, 1, 8), 99.0, concept = "   "))
        repo.insertTransaction(expense("e", millis(2026, 1, 9), 99.0, concept = ""))

        val top = repo.getTopConcepts(Period.Month(YearMonth.of(2026, 1)), limit = 10).first()
        assertEquals(listOf("Rent", "Netflix"), top.map { it.concept })
        assertEquals(22.0, top[1].total, 0.001)
        assertEquals(2, top[1].count)
    }

    @Test
    fun balanceTimeline_reportsTheGapBetweenCheckpoints() = runBlocking {
        repo.insertTransaction(
            Transaction(
                id = "i1", amount = 50.0, note = "", dateTimestamp = millis(2026, 2, 10), categoryId = "c",
                walletId = "A", type = TransactionType.INCOME
            )
        )
        repo.setBalanceCheckpoint("A", "2026-03", 500.0)
        val gap = repo.getBalanceTimeline().first().gaps().single { it.walletId == "A" }
        // 100 at the start of January + 50 recorded = 150, but March is asserted as 500.
        assertEquals(350.0, gap.amount, 0.001)
        assertEquals(YearMonth.of(2026, 1), gap.from)
        assertEquals(YearMonth.of(2026, 3), gap.to)
    }

    @Test
    fun settlingAGap_closesItAndKeepsTheBalanceAfterTheCheckpoint() = runBlocking {
        repo.setBalanceCheckpoint("A", "2026-03", 500.0)
        val before = repo.getBalanceTimeline().first().gaps().single { it.walletId == "A" }

        repo.insertTransaction(com.example.myapplication.data.balance.planGapSettlement(before))

        assertEquals(emptyList<com.example.myapplication.data.balance.BalanceGap>(), repo.getBalanceTimeline().first().gaps())
        assertEquals(500.0, opening("A", "2026-03"), 0.001)
        assertEquals(500.0, opening("A", "2026-06"), 0.001)
        // The adjustment sits in February, inside the period it settles.
        assertEquals(100.0 + before.amount, opening("A", "2026-03") - 0.0, 0.001)
    }

    @Test
    fun enteringHistoryBeforeTheFirstCheckpoint_neverMovesTodaysBalance() = runBlocking {
        val today = opening("A", "2026-06")
        repo.insertTransaction(
            Transaction(
                id = "old", amount = 999.0, note = "", dateTimestamp = millis(2025, 5, 3), categoryId = "c",
                walletId = "A", type = TransactionType.EXPENSE
            )
        )
        assertEquals(today, opening("A", "2026-06"), 0.0)
    }

    private fun spend(id: String, ts: Long, category: String, sub: String? = null, type: TransactionType = TransactionType.EXPENSE) = Transaction(
        id = id, amount = 10.0, note = "", dateTimestamp = ts, categoryId = category, subCategoryId = sub,
        walletId = "A", type = type
    )

    @Test
    fun transactionsForPeriod_respectsBoundsOrderAndFilters() = runBlocking {
        repo.insertTransaction(spend("jan", millis(2026, 1, 31), "food"))
        repo.insertTransaction(spend("feb1", millis(2026, 2, 1), "food", sub = "groceries"))
        repo.insertTransaction(spend("feb2", millis(2026, 2, 20), "food"))
        repo.insertTransaction(spend("feb3", millis(2026, 2, 21), "fun"))
        repo.insertTransaction(spend("feb4", millis(2026, 2, 22), "salary", type = TransactionType.INCOME))
        repo.insertTransaction(spend("mar", millis(2026, 3, 1), "food"))
        val feb = Period.Month(YearMonth.of(2026, 2))

        fun ids(filter: PeriodFilter) = runBlocking { repo.getTransactionsForPeriod(feb, filter).first().map { it.id } }

        // Start inclusive, end exclusive, newest first.
        assertEquals(listOf("feb4", "feb3", "feb2", "feb1"), ids(PeriodFilter()))
        assertEquals(listOf("feb2", "feb1"), ids(PeriodFilter(categoryId = "food")))
        assertEquals(listOf("feb1"), ids(PeriodFilter(categoryId = "food", subCategoryId = "groceries")))
        assertEquals(listOf("feb2"), ids(PeriodFilter(categoryId = "food", withoutSubcategory = true)))
        assertEquals(listOf("feb4"), ids(PeriodFilter(type = "INCOME")))
        assertEquals(emptyList<String>(), ids(PeriodFilter(walletId = "B")))
    }

    @Test
    fun budgetsForPeriod_coverOnlyTheMonthsOfThePeriod() = runBlocking {
        repo.updateCategoryBudget("food", "2025-12", 1.0)
        repo.updateCategoryBudget("food", "2026-01", 100.0)
        repo.updateCategoryBudget("food", "2026-02", 120.0)
        repo.updateCategoryBudget("food", "2026-04", 9.0)
        repo.updateSubcategoryBudget("groceries", "2026-02", 70.0)

        val budgets = repo.getBudgets(Period.MonthRange(YearMonth.of(2026, 1), YearMonth.of(2026, 3))).first()
        assertEquals(listOf("2026-01", "2026-02"), budgets.categoryBudgets.map { it.monthYear }.sorted())
        assertEquals(listOf("groceries"), budgets.subcategoryBudgets.map { it.subCategoryId })
    }

    // ---- recurring rules -------------------------------------------------------------------------

    private fun rule(id: String, walletId: String, toWalletId: String? = null) = com.example.myapplication.data.model.RecurringRule(
        id = id, type = if (toWalletId != null) TransactionType.TRANSFER else TransactionType.EXPENSE, amount = 50.0,
        walletId = walletId, toWalletId = toWalletId, concept = id, dayOfMonth = 5, startMonth = "2026-01"
    )

    private fun occurrence(ruleId: String, month: String) = com.example.myapplication.data.model.RecurringOccurrence(
        ruleId, month, com.example.myapplication.data.model.OccurrenceStatus.SKIPPED
    )

    @Test
    fun editingARule_keepsItsOccurrenceHistory() = runBlocking {
        repo.saveRecurringRule(rule("r1", "A"))
        repo.saveOccurrence(occurrence("r1", "2026-01"))
        repo.saveRecurringRule(rule("r1", "A").copy(amount = 75.0))
        assertEquals(75.0, repo.getRecurringRules().first().single().amount, 0.0)
        assertEquals(1, repo.getRecurringOccurrences().first().size)
    }

    @Test
    fun deletingARule_removesItsOccurrences_butNotOthers() = runBlocking {
        repo.saveRecurringRule(rule("r1", "A"))
        repo.saveRecurringRule(rule("r2", "A"))
        repo.saveOccurrence(occurrence("r1", "2026-01"))
        repo.saveOccurrence(occurrence("r2", "2026-01"))
        repo.deleteRecurringRule("r1")
        assertEquals(listOf("r2"), repo.getRecurringRules().first().map { it.id })
        assertEquals(listOf("r2"), repo.getRecurringOccurrences().first().map { it.ruleId })
    }

    @Test
    fun deletingAWallet_deletesRulesThatUseItAsSourceOrDestination() = runBlocking {
        repo.saveRecurringRule(rule("fromC", "C"))
        repo.saveRecurringRule(rule("toC", "A", "C"))
        repo.saveRecurringRule(rule("other", "A"))
        repo.saveOccurrence(occurrence("fromC", "2026-01"))
        repo.deleteWallet("C", alsoDeleteTransactions = true)
        assertEquals(listOf("other"), repo.getRecurringRules().first().map { it.id })
        assertEquals(emptyList<String>(), repo.getRecurringOccurrences().first().map { it.ruleId })
    }

    @Test
    fun backupRoundTrip_carriesRecurringRulesAndOccurrences() = runBlocking {
        repo.saveRecurringRule(rule("r1", "A"))
        repo.saveOccurrence(occurrence("r1", "2026-01"))
        val bundle = repo.readBackup("USD")
        repo.deleteRecurringRule("r1")
        repo.restoreBackup(bundle)
        assertEquals(listOf("r1"), repo.getRecurringRules().first().map { it.id })
        assertEquals(1, repo.getRecurringOccurrences().first().size)
    }
}
