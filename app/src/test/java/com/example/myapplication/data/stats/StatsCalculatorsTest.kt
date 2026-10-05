package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatsCalculatorsTest {

    private fun row(
        type: TransactionType,
        total: Double,
        month: String = "2026-01",
        category: String = "c1",
        sub: String? = null,
        wallet: String = "w1"
    ) = StatRow(month, type, category, sub, wallet, total, 1)

    private val jan = YearMonth.of(2026, 1)

    // ---- cash flow --------------------------------------------------------------------------

    @Test
    fun `cash flow counts only income and expense`() {
        val flow = cashFlow(
            listOf(
                row(TransactionType.INCOME, 1000.0),
                row(TransactionType.EXPENSE, 300.0),
                row(TransactionType.EXPENSE, 200.0, category = "c2"),
                row(TransactionType.TRANSFER, 400.0),
                row(TransactionType.LOAN_GIVEN, 50.0),
                row(TransactionType.LOAN_TAKEN, 70.0),
                row(TransactionType.ADJUSTMENT, -25.0)
            )
        )
        assertEquals(1000.0, flow.income, 0.0)
        assertEquals(500.0, flow.expense, 0.0)
        assertEquals(500.0, flow.net, 0.0)
        assertEquals(-25.0, flow.adjustments, 0.0)
        assertEquals(0.5, flow.savingsRate!!, 1e-9)
    }

    @Test
    fun `empty input is all zeros and has no savings rate`() {
        val flow = cashFlow(emptyList())
        assertEquals(0.0, flow.income, 0.0)
        assertEquals(0.0, flow.expense, 0.0)
        assertEquals(0.0, flow.net, 0.0)
        assertNull(flow.savingsRate)
    }

    @Test
    fun `zero income gives no savings rate even with expenses`() {
        val flow = cashFlow(listOf(row(TransactionType.EXPENSE, 80.0)))
        assertEquals(-80.0, flow.net, 0.0)
        assertNull(flow.savingsRate)
    }

    @Test
    fun `overspending gives a negative savings rate`() {
        val flow = cashFlow(listOf(row(TransactionType.INCOME, 100.0), row(TransactionType.EXPENSE, 150.0)))
        assertEquals(-0.5, flow.savingsRate!!, 1e-9)
    }

    @Test
    fun `cash flow rounds float noise`() {
        val flow = cashFlow(listOf(row(TransactionType.EXPENSE, 0.1), row(TransactionType.EXPENSE, 0.2)))
        assertEquals(0.3, flow.expense, 0.0)
    }

    @Test
    fun `monthly cash flow includes empty months in order`() {
        val rows = listOf(
            row(TransactionType.INCOME, 100.0, month = "2026-01"),
            row(TransactionType.EXPENSE, 40.0, month = "2026-03")
        )
        val result = monthlyCashFlow(rows, listOf(jan, jan.plusMonths(1), jan.plusMonths(2)))
        assertEquals(listOf(jan, jan.plusMonths(1), jan.plusMonths(2)), result.map { it.month })
        assertEquals(100.0, result[0].cashFlow.income, 0.0)
        assertEquals(0.0, result[1].cashFlow.income, 0.0)
        assertEquals(0.0, result[1].cashFlow.expense, 0.0)
        assertEquals(40.0, result[2].cashFlow.expense, 0.0)
    }

    // ---- breakdowns -------------------------------------------------------------------------

    @Test
    fun `category breakdown sums wallets and subcategories, sorts and shares`() {
        val rows = listOf(
            row(TransactionType.EXPENSE, 60.0, category = "food", sub = "groceries"),
            row(TransactionType.EXPENSE, 20.0, category = "food", wallet = "w2"),
            row(TransactionType.EXPENSE, 20.0, category = "rent"),
            row(TransactionType.INCOME, 999.0, category = "salary"),
            row(TransactionType.TRANSFER, 500.0, category = "")
        )
        val result = categoryBreakdown(rows)
        assertEquals(listOf("food", "rent"), result.map { it.categoryId })
        assertEquals(80.0, result[0].total, 0.0)
        assertEquals(0.8, result[0].share, 1e-9)
        assertEquals(0.2, result[1].share, 1e-9)
    }

    @Test
    fun `category breakdown of nothing is empty`() {
        assertEquals(emptyList<CategoryTotal>(), categoryBreakdown(emptyList()))
        assertEquals(emptyList<CategoryTotal>(), categoryBreakdown(listOf(row(TransactionType.INCOME, 5.0))))
    }

    @Test
    fun `subcategory breakdown keeps general apart from named subcategories`() {
        val rows = listOf(
            row(TransactionType.EXPENSE, 30.0, category = "food", sub = null),
            row(TransactionType.EXPENSE, 70.0, category = "food", sub = "groceries")
        )
        val result = subcategoryBreakdown(rows)
        assertEquals(listOf("groceries", null), result.map { it.subCategoryId })
        assertEquals(0.7, result[0].share, 1e-9)
    }

    @Test
    fun `rounded percentages always add up to 100`() {
        val thirds = roundedPercentages(listOf(1.0 / 3, 1.0 / 3, 1.0 / 3))
        assertEquals(100, thirds.sum())
        assertEquals(listOf(34, 33, 33), thirds)

        val uneven = roundedPercentages(listOf(0.505, 0.495))
        assertEquals(100, uneven.sum())

        val many = roundedPercentages(List(7) { 1.0 })
        assertEquals(100, many.sum())
        assertTrue(many.all { it == 14 || it == 15 })
    }

    @Test
    fun `rounded percentages handle empty and zero input`() {
        assertEquals(emptyList<Int>(), roundedPercentages(emptyList()))
        assertEquals(listOf(0, 0), roundedPercentages(listOf(0.0, 0.0)))
        assertEquals(listOf(100), roundedPercentages(listOf(0.42)))
    }

    // ---- comparison -------------------------------------------------------------------------

    @Test
    fun `comparison reports change and percent`() {
        val cmp = periodComparison(CashFlow(1200.0, 600.0, 0.0), CashFlow(1000.0, 800.0, 0.0))
        assertEquals(200.0, cmp.income.change, 0.0)
        assertEquals(20.0, cmp.income.changePercent!!, 1e-9)
        assertEquals(-200.0, cmp.expense.change, 0.0)
        assertEquals(-25.0, cmp.expense.changePercent!!, 1e-9)
        assertEquals(400.0, cmp.net.change, 0.0)
        assertEquals(200.0, cmp.net.previous, 0.0)
    }

    @Test
    fun `percent change is null when the previous value is zero`() {
        val cmp = periodComparison(CashFlow(500.0, 100.0, 0.0), CashFlow(0.0, 0.0, 0.0))
        assertNull(cmp.income.changePercent)
        assertEquals(500.0, cmp.income.change, 0.0)
    }

    @Test
    fun `percent change of a negative baseline uses its magnitude`() {
        val d = Delta(current = -50.0, previous = -100.0)
        assertEquals(50.0, d.changePercent!!, 1e-9)
    }

    @Test
    fun `category deltas cover categories present in only one period`() {
        val current = listOf(CategoryTotal("food", 120.0, 0.6), CategoryTotal("fun", 80.0, 0.4))
        val previous = listOf(CategoryTotal("food", 100.0, 0.5), CategoryTotal("rent", 100.0, 0.5))
        val deltas = categoryDeltas(current, previous)
        assertEquals(setOf("food", "fun", "rent"), deltas.map { it.categoryId }.toSet())
        assertEquals(listOf("rent", "fun", "food"), deltas.map { it.categoryId })
        assertEquals(-100.0, deltas.first { it.categoryId == "rent" }.delta.change, 0.0)
        assertNull(deltas.first { it.categoryId == "fun" }.delta.changePercent)
    }

    // ---- pace -------------------------------------------------------------------------------

    @Test
    fun `pace compares spending with an even use of the budget`() {
        // Day 10 of a 30-day month (June): budget 300, spent 80.
        val pace = monthPace(300.0, 80.0, LocalDate.of(2026, 6, 10), YearMonth.of(2026, 6))!!
        assertEquals(10, pace.daysElapsed)
        assertEquals(30, pace.daysInMonth)
        assertEquals(100.0, pace.expectedSpentByNow, 0.0)
        assertEquals(240.0, pace.projectedMonthEnd, 0.0)
        assertTrue(pace.onTrack)
    }

    @Test
    fun `pace flags a projection above the budget`() {
        val pace = monthPace(300.0, 150.0, LocalDate.of(2026, 6, 10), YearMonth.of(2026, 6))!!
        assertEquals(450.0, pace.projectedMonthEnd, 0.0)
        assertFalse(pace.onTrack)
    }

    @Test
    fun `pace on the last day is the spent amount`() {
        val pace = monthPace(300.0, 290.0, LocalDate.of(2026, 6, 30), YearMonth.of(2026, 6))!!
        assertEquals(290.0, pace.projectedMonthEnd, 0.0)
        assertEquals(300.0, pace.expectedSpentByNow, 0.0)
    }

    @Test
    fun `pace is null without a budget or outside the month`() {
        assertNull(monthPace(0.0, 10.0, LocalDate.of(2026, 6, 10), YearMonth.of(2026, 6)))
        assertNull(monthPace(300.0, 10.0, LocalDate.of(2026, 7, 1), YearMonth.of(2026, 6)))
    }

    // ---- safe to spend ----------------------------------------------------------------------

    @Test
    fun `safe to spend divides the remaining budget by the days left including today`() {
        // June 21 -> 10 days left (21..30). Budget 600, spent 300 -> 300 / 10.
        val s = safeToSpend(600.0, 300.0, 5000.0, LocalDate.of(2026, 6, 21), YearMonth.of(2026, 6))!!
        assertEquals(10, s.daysLeft)
        assertEquals(30.0, s.perDay, 0.0)
        assertEquals(300.0, s.remaining, 0.0)
        assertFalse(s.overspent)
        assertFalse(s.limitedByBalance)
    }

    @Test
    fun `safe to spend on the last day is the whole remainder`() {
        val s = safeToSpend(600.0, 500.0, 5000.0, LocalDate.of(2026, 6, 30), YearMonth.of(2026, 6))!!
        assertEquals(1, s.daysLeft)
        assertEquals(100.0, s.perDay, 0.0)
    }

    @Test
    fun `safe to spend is capped by the spendable balance`() {
        val s = safeToSpend(600.0, 0.0, 100.0, LocalDate.of(2026, 6, 21), YearMonth.of(2026, 6))!!
        assertEquals(10.0, s.perDay, 0.0)
        assertEquals(600.0, s.remaining, 0.0)
        assertTrue(s.limitedByBalance)
    }

    @Test
    fun `negative spendable balance gives zero per day`() {
        val s = safeToSpend(600.0, 0.0, -50.0, LocalDate.of(2026, 6, 21), YearMonth.of(2026, 6))!!
        assertEquals(0.0, s.perDay, 0.0)
        assertTrue(s.limitedByBalance)
    }

    @Test
    fun `overspent budget gives zero per day and the overspent flag`() {
        val s = safeToSpend(300.0, 350.0, 5000.0, LocalDate.of(2026, 6, 10), YearMonth.of(2026, 6))!!
        assertEquals(0.0, s.perDay, 0.0)
        assertEquals(0.0, s.remaining, 0.0)
        assertTrue(s.overspent)
    }

    @Test
    fun `upcoming recurring expenses are reserved before dividing`() {
        val s = safeToSpend(600.0, 300.0, 5000.0, LocalDate.of(2026, 6, 21), YearMonth.of(2026, 6), upcomingRecurring = 100.0)!!
        assertEquals(200.0, s.remaining, 0.0)
        assertEquals(20.0, s.perDay, 0.0)
    }

    @Test
    fun `safe to spend is null without a budget or outside the month`() {
        assertNull(safeToSpend(0.0, 0.0, 100.0, LocalDate.of(2026, 6, 10), YearMonth.of(2026, 6)))
        assertNull(safeToSpend(300.0, 0.0, 100.0, LocalDate.of(2026, 5, 31), YearMonth.of(2026, 6)))
    }

    @Test
    fun `safe to spend rounds to cents`() {
        val s = safeToSpend(100.0, 0.0, 5000.0, LocalDate.of(2026, 6, 28), YearMonth.of(2026, 6))!!
        // 3 days left: 100 / 3
        assertEquals(33.33, s.perDay, 0.0)
    }

    // ---- net worth --------------------------------------------------------------------------

    private fun wallet(id: String, savings: Boolean = false) =
        Wallet(id = id, name = id, colorHex = "#000000", iconName = "Wallet", creationTimestamp = 0L, initialBalance = 0.0, isSavings = savings)

    private fun loan(type: TransactionType, amount: Double, person: String?) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "", walletId = "w1", type = type, personId = person
    )

    @Test
    fun `net worth adds loans owed to you and subtracts loans you owe`() {
        val nw = netWorth(
            wallets = listOf(wallet("cash"), wallet("bank")),
            balances = mapOf("cash" to 100.0, "bank" to 900.0),
            reservedByWallet = emptyMap(),
            loanTransactions = listOf(
                loan(TransactionType.LOAN_GIVEN, 200.0, "ana"),
                loan(TransactionType.LOAN_TAKEN, 50.0, "ana"),
                loan(TransactionType.LOAN_TAKEN, 80.0, "ben")
            )
        )
        assertEquals(150.0, nw.owedToYou, 0.0)
        assertEquals(80.0, nw.youOwe, 0.0)
        assertEquals(1000.0 + 150.0 - 80.0, nw.total, 0.0)
        assertEquals(1000.0, nw.spendable, 0.0)
        assertEquals(0.0, nw.reserved, 0.0)
    }

    @Test
    fun `loans are netted per person, not across people`() {
        val nw = netWorth(
            wallets = listOf(wallet("cash")),
            balances = mapOf("cash" to 0.0),
            reservedByWallet = emptyMap(),
            loanTransactions = listOf(
                loan(TransactionType.LOAN_GIVEN, 100.0, "ana"),
                loan(TransactionType.LOAN_TAKEN, 100.0, "ben")
            )
        )
        assertEquals(100.0, nw.owedToYou, 0.0)
        assertEquals(100.0, nw.youOwe, 0.0)
        assertEquals(0.0, nw.total, 0.0)
    }

    @Test
    fun `reserved pot money counts in the total but not as spendable`() {
        val nw = netWorth(
            wallets = listOf(wallet("cash"), wallet("save", savings = true)),
            balances = mapOf("cash" to 200.0, "save" to 1000.0),
            reservedByWallet = mapOf("save" to 700.0),
            loanTransactions = emptyList()
        )
        assertEquals(1200.0, nw.total, 0.0)
        assertEquals(500.0, nw.spendable, 0.0)
        assertEquals(700.0, nw.reserved, 0.0)
    }

    @Test
    fun `over-reserved savings wallet never makes spendable negative`() {
        val nw = netWorth(
            wallets = listOf(wallet("save", savings = true)),
            balances = mapOf("save" to 100.0),
            reservedByWallet = mapOf("save" to 300.0),
            loanTransactions = emptyList()
        )
        assertEquals(0.0, nw.spendable, 0.0)
    }

    @Test
    fun `non-loan transactions are ignored by net worth`() {
        val nw = netWorth(
            wallets = listOf(wallet("cash")),
            balances = mapOf("cash" to 50.0),
            reservedByWallet = emptyMap(),
            loanTransactions = listOf(loan(TransactionType.EXPENSE, 999.0, "ana"))
        )
        assertEquals(50.0, nw.total, 0.0)
    }

    @Test
    fun `wallet without a balance entry counts as zero`() {
        val nw = netWorth(listOf(wallet("ghost")), emptyMap(), emptyMap(), emptyList())
        assertEquals(0.0, nw.total, 0.0)
    }

    // ---- loan balance per person --------------------------------------------------------------

    private fun loan(person: String?, type: TransactionType, amount: Double) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "", walletId = "w1", type = type, personId = person
    )

    @Test
    fun `a persons loan balance is given minus taken rounded to cents`() {
        val loans = listOf(
            loan("p1", TransactionType.LOAN_GIVEN, 100.10),
            loan("p1", TransactionType.LOAN_TAKEN, 40.05),
            loan("p2", TransactionType.LOAN_GIVEN, 999.0)
        )
        assertEquals(60.05, personLoanBalance("p1", loans), 0.0)
        assertEquals(0.0, personLoanBalance("nobody", loans), 0.0)
    }

    @Test
    fun `a repaid loan has a zero balance`() {
        val loans = listOf(loan("p1", TransactionType.LOAN_GIVEN, 0.1), loan("p1", TransactionType.LOAN_GIVEN, 0.2), loan("p1", TransactionType.LOAN_TAKEN, 0.3))
        assertEquals(0.0, personLoanBalance("p1", loans), 0.0)
    }
}
