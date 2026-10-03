package com.example.myapplication.data.stats

import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.balance.deltasFromTransactions
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatisticsReportTest {

    private val food = Category("food", "Food", "x", "#FF9800", TransactionType.EXPENSE)
    private val fun_ = Category("fun", "Fun", "x", "#9C27B0", TransactionType.EXPENSE)
    private val rent = Category("rent", "Rent", "x", "#2196F3", TransactionType.EXPENSE)
    private val salary = Category("salary", "Salary", "x", "#4CAF50", TransactionType.INCOME)
    private val groceries = Subcategory("groceries", "food", "Groceries")

    private val jan = YearMonth.of(2026, 1)
    private val feb = YearMonth.of(2026, 2)
    private val mar = YearMonth.of(2026, 3)
    private val today = LocalDate.of(2026, 3, 15)

    private fun row(type: TransactionType, total: Double, month: String, category: String, sub: String? = null, wallet: String = "w1") =
        StatRow(month, type, category, sub, wallet, total, 1)

    private fun input(
        period: Period = Period.MonthRange(jan, mar),
        rows: List<StatRow> = emptyList(),
        previous: List<StatRow> = emptyList(),
        concepts: List<ConceptTotal> = emptyList(),
        categoryBudgets: List<CategoryBudget> = emptyList(),
        timeline: BalanceTimeline = BalanceTimeline(),
        trend: String? = null,
        today: LocalDate = this.today
    ) = StatisticsInput(
        period = period, rows = rows, previousRows = previous, topConcepts = concepts,
        categories = listOf(food, fun_, rent, salary), subcategories = listOf(groceries),
        categoryBudgets = categoryBudgets, subcategoryBudgets = emptyList(),
        timeline = timeline, walletIds = listOf("w1"), today = today, trendCategoryId = trend
    )

    private val sample = listOf(
        row(TransactionType.INCOME, 3000.0, "2026-01", "salary"),
        row(TransactionType.INCOME, 3000.0, "2026-03", "salary"),
        row(TransactionType.EXPENSE, 600.0, "2026-01", "food", "groceries"),
        row(TransactionType.EXPENSE, 100.0, "2026-01", "food"),
        row(TransactionType.EXPENSE, 200.0, "2026-02", "fun"),
        row(TransactionType.EXPENSE, 1000.0, "2026-03", "rent"),
        row(TransactionType.TRANSFER, 500.0, "2026-02", ""),
        row(TransactionType.LOAN_GIVEN, 50.0, "2026-02", ""),
        row(TransactionType.ADJUSTMENT, 25.0, "2026-02", "")
    )

    // ---- overview ---------------------------------------------------------------------------

    @Test
    fun `overview counts only income and expenses and reports adjustments apart`() {
        val o = buildStatisticsReport(input(rows = sample)).overview
        assertEquals(6000.0, o.cashFlow.income, 0.0)
        assertEquals(1900.0, o.cashFlow.expense, 0.0)
        assertEquals(4100.0, o.cashFlow.net, 0.0)
        assertEquals(25.0, o.cashFlow.adjustments, 0.0)
    }

    @Test
    fun `monthly series has an entry for every month including empty ones`() {
        val o = buildStatisticsReport(input(rows = sample)).overview
        assertEquals(listOf(jan, feb, mar), o.monthly.map { it.month })
        assertEquals(0.0, o.monthly[1].cashFlow.income, 0.0)
        assertEquals(200.0, o.monthly[1].cashFlow.expense, 0.0)
    }

    @Test
    fun `comparison against an empty previous period has no percentage`() {
        val o = buildStatisticsReport(input(rows = sample)).overview
        assertFalse(o.hasPrevious)
        assertNull(o.comparison.expense.changePercent)
        assertEquals(1900.0, o.comparison.expense.change, 0.0)
    }

    @Test
    fun `comparison with data in the previous period gives deltas and percentages`() {
        val previous = listOf(
            row(TransactionType.INCOME, 5000.0, "2025-10", "salary"),
            row(TransactionType.EXPENSE, 2000.0, "2025-10", "rent")
        )
        val o = buildStatisticsReport(input(rows = sample, previous = previous)).overview
        assertTrue(o.hasPrevious)
        assertEquals(-100.0, o.comparison.expense.change, 0.0)
        assertEquals(-5.0, o.comparison.expense.changePercent!!, 1e-9)
        assertEquals(1000.0, o.comparison.income.change, 0.0)
    }

    @Test
    fun `movers are the biggest category changes including categories new to the period`() {
        val previous = listOf(row(TransactionType.EXPENSE, 400.0, "2025-12", "rent"), row(TransactionType.EXPENSE, 50.0, "2025-12", "fun"))
        val movers = buildStatisticsReport(input(rows = sample, previous = previous)).overview.movers
        assertEquals(listOf("food", "rent", "fun"), movers.map { it.categoryId })
        assertEquals(700.0, movers.first().delta.change, 0.0)
        assertEquals("Food", movers.first().name)
        assertTrue(movers.size <= 3)
        assertTrue(movers.any { it.categoryId == "food" })
    }

    @Test
    fun `gaps are listed only when they start inside the period`() {
        val timeline = BalanceTimeline(
            listOf(
                WalletMonthlyConfig("w1", "2025-06", 100.0), WalletMonthlyConfig("w1", "2026-02", 500.0),
                WalletMonthlyConfig("w1", "2026-12", 900.0)
            ),
            emptyList()
        )
        val o = buildStatisticsReport(input(rows = sample, timeline = timeline)).overview
        assertEquals(listOf(feb), o.gaps.map { it.to })
    }

    // ---- spending ---------------------------------------------------------------------------

    @Test
    fun `spending rows are ranked and their percents add to exactly 100`() {
        val s = buildStatisticsReport(input(rows = sample)).spending
        assertEquals(listOf("rent", "food", "fun"), s.rows.map { it.categoryId })
        assertEquals(100, s.rows.sumOf { it.percent })
        assertEquals(1900.0, s.totalExpense, 0.0)
        assertEquals(1.0, s.rows.sumOf { it.share }, 1e-9)
    }

    @Test
    fun `subcategories are listed with General for unassigned spending`() {
        val food = buildStatisticsReport(input(rows = sample)).spending.rows.single { it.categoryId == "food" }
        assertEquals(listOf("Groceries", "General"), food.subcategories.map { it.name })
        assertEquals(600.0 / 700.0, food.subcategories.first().share, 1e-9)
    }

    @Test
    fun `spending delta compares with the previous period and top concepts pass through`() {
        val previous = listOf(row(TransactionType.EXPENSE, 500.0, "2025-12", "rent"))
        val concepts = listOf(ConceptTotal("Netflix", 12.0, 3))
        val s = buildStatisticsReport(input(rows = sample, previous = previous, concepts = concepts)).spending
        assertEquals(500.0, s.rows.first { it.categoryId == "rent" }.delta.previous, 0.0)
        assertEquals(100.0, s.rows.first { it.categoryId == "rent" }.delta.change / 5.0, 0.0)
        assertEquals(concepts, s.topConcepts)
    }

    @Test
    fun `spending on a deleted category is shown as uncategorized`() {
        val rows = listOf(row(TransactionType.EXPENSE, 40.0, "2026-01", "gone"))
        val s = buildStatisticsReport(input(rows = rows)).spending
        assertEquals("Uncategorized", s.rows.single().name)
    }

    @Test
    fun `no spending gives no rows and no division by zero`() {
        val s = buildStatisticsReport(input(rows = listOf(row(TransactionType.INCOME, 10.0, "2026-01", "salary")))).spending
        assertTrue(s.rows.isEmpty())
        assertEquals(0.0, s.totalExpense, 0.0)
    }

    // ---- budgets ----------------------------------------------------------------------------

    @Test
    fun `budgets are summed over the period and compared with actual spending`() {
        val budgets = listOf(
            CategoryBudget("rent", "2026-01", 1000.0), CategoryBudget("rent", "2026-02", 1000.0), CategoryBudget("rent", "2026-03", 1000.0),
            CategoryBudget("food", "2026-01", 300.0)
        )
        val b = buildStatisticsReport(input(rows = sample, categoryBudgets = budgets)).budgets
        val rent = b.rows.single { it.categoryId == "rent" }
        assertEquals(3000.0, rent.budget, 0.0)
        assertEquals(1000.0, rent.actual, 0.0)
        assertFalse(rent.isOver)
        val food = b.rows.single { it.categoryId == "food" }
        assertEquals(300.0, food.budget, 0.0)
        assertEquals(700.0, food.actual, 0.0)
        assertTrue(food.isOver)
        assertEquals(3300.0, b.totalBudget, 0.0)
        assertEquals(1900.0, b.totalActual, 0.0)
        assertTrue(b.hasAnyBudget)
    }

    @Test
    fun `without budgets the report says so and still lists spending`() {
        val b = buildStatisticsReport(input(rows = sample)).budgets
        assertFalse(b.hasAnyBudget)
        assertEquals(0.0, b.totalBudget, 0.0)
        assertTrue(b.rows.isNotEmpty())
        assertNull(b.pace)
    }

    @Test
    fun `categories with neither budget nor spending are left out`() {
        val b = buildStatisticsReport(input(rows = sample)).budgets
        assertFalse(b.rows.any { it.categoryId == "salary" })
    }

    @Test
    fun `pace is reported only for the month that is running`() {
        val running = Period.Month(mar)
        val rows = listOf(row(TransactionType.EXPENSE, 400.0, "2026-03", "rent"))
        val budgets = listOf(CategoryBudget("rent", "2026-03", 1000.0))
        val pace = buildStatisticsReport(input(period = running, rows = rows, categoryBudgets = budgets)).budgets.pace
        assertNotNull(pace)
        assertEquals(15, pace!!.daysElapsed)

        val past = buildStatisticsReport(input(period = Period.Month(feb), rows = rows, categoryBudgets = budgets)).budgets.pace
        assertNull(past)
        val range = buildStatisticsReport(input(period = Period.MonthRange(feb, mar), rows = rows, categoryBudgets = budgets)).budgets.pace
        assertNull(range)
    }

    @Test
    fun `pace needs a budget`() {
        val rows = listOf(row(TransactionType.EXPENSE, 400.0, "2026-03", "rent"))
        assertNull(buildStatisticsReport(input(period = Period.Month(mar), rows = rows)).budgets.pace)
    }

    // ---- trends -----------------------------------------------------------------------------

    @Test
    fun `trend series line up with the months and carry savings rate`() {
        val t = buildStatisticsReport(input(rows = sample)).trends
        assertEquals(listOf(jan, feb, mar), t.months)
        assertEquals(listOf(700.0, 200.0, 1000.0), t.expense)
        assertEquals(listOf(3000.0, 0.0, 3000.0), t.income)
        assertEquals(listOf(2300.0, -200.0, 2000.0), t.net)
        assertEquals(2300.0 / 3000.0, t.savingsRate[0]!!, 1e-9)
        assertNull(t.savingsRate[1])
    }

    @Test
    fun `total balance series comes from the balance timeline and survives gaps`() {
        val txs = listOf(
            Transaction(amount = 100.0, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w1", type = TransactionType.INCOME, monthYear = "2026-01"),
            Transaction(amount = 40.0, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w1", type = TransactionType.EXPENSE, monthYear = "2026-02")
        )
        val timeline = BalanceTimeline(listOf(WalletMonthlyConfig("w1", "2026-01", 500.0)), deltasFromTransactions(txs))
        val t = buildStatisticsReport(input(rows = sample, timeline = timeline)).trends
        assertEquals(listOf(500.0, 600.0, 560.0), t.totalBalance)
    }

    @Test
    fun `balance is unknown when no wallet has a checkpoint`() {
        val t = buildStatisticsReport(input(rows = sample)).trends
        assertEquals(listOf(null, null, null), t.totalBalance)
    }

    @Test
    fun `a category trend lists that category month by month`() {
        val t = buildStatisticsReport(input(rows = sample, trend = "food")).trends
        assertEquals(listOf(700.0, 0.0, 0.0), t.category!!.values)
        assertEquals("Food", t.category!!.name)
        assertNull(buildStatisticsReport(input(rows = sample)).trends.category)
    }

    @Test
    fun `an empty period still builds a complete report`() {
        val report = buildStatisticsReport(input())
        assertEquals(0.0, report.overview.cashFlow.net, 0.0)
        assertEquals(3, report.trends.months.size)
        assertTrue(report.spending.rows.isEmpty())
    }
}
