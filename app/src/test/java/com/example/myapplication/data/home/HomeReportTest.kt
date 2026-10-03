package com.example.myapplication.data.home

import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.PotRuleType
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class HomeReportTest {

    private val today = LocalDate.of(2026, 3, 15)
    private val march = YearMonth.of(2026, 3)
    private val zone = ZoneOffset.UTC

    private fun millis(date: LocalDate, hour: Int = 12) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun wallet(id: String = "w1", savings: Boolean = false, created: LocalDate = LocalDate.of(2026, 1, 1)) =
        Wallet(id, id, "#000000", "Wallet", millis(created), 0.0, savings)

    private fun category(id: String, type: TransactionType = TransactionType.EXPENSE) = Category(id, id.replaceFirstChar { it.uppercase() }, "x", "#FF0000", type)

    private fun expense(amount: Double, category: String = "food", id: String = "t$amount$category") = Transaction(
        id = id, amount = amount, note = "", dateTimestamp = millis(today), categoryId = category,
        walletId = "w1", type = TransactionType.EXPENSE, monthYear = "2026-03"
    )

    private fun data(
        opening: Double = 1000.0,
        transactions: List<Transaction> = emptyList(),
        budgets: Map<String, Double> = mapOf("food" to 300.0),
        wallets: List<Wallet> = listOf(wallet()),
        categories: List<Category> = listOf(category("food"), category("rent")),
        monthYear: String = "2026-03"
    ) = MonthlyData(
        monthYear = monthYear,
        wallets = wallets,
        walletConfigs = wallets.map { WalletMonthlyConfig(it.id, monthYear, opening) },
        transactions = transactions,
        categories = categories,
        categoryBudgets = budgets
    )

    private fun input(
        data: MonthlyData = data(),
        month: YearMonth = march,
        reserved: Map<String, Double> = emptyMap(),
        loans: List<Transaction> = emptyList(),
        pots: List<SavingPot> = emptyList(),
        balances: Map<String, Double> = emptyMap(),
        entries: List<SavingEntry> = emptyList(),
        gaps: List<BalanceGap> = emptyList()
    ) = HomeInput(month, today, data, reserved, loans, pots, balances, entries, gaps, zone)

    // ---- hero -------------------------------------------------------------------------------

    @Test
    fun `running month with a budget shows safe to spend per remaining day`() {
        val report = buildHomeReport(input(data(transactions = listOf(expense(100.0)))))
        val hero = report.hero as Hero.Daily
        // Budget 300, spent 100 -> 200 left over 17 days (15th..31st): 11.76 a day.
        assertEquals(200.0, hero.value.remaining, 0.0)
        assertEquals(17, hero.value.daysLeft)
        assertEquals(11.76, hero.value.perDay, 0.0)
        assertEquals(900.0, hero.spendable, 0.0)
        assertTrue(report.isRunningMonth)
        assertEquals(15, hero.pace!!.daysElapsed)
    }

    @Test
    fun `safe to spend is capped by the spendable money`() {
        val hero = buildHomeReport(input(data(opening = 120.0, transactions = listOf(expense(100.0))))).hero as Hero.Daily
        // Only 20 is left in the wallet even though 200 of budget remains.
        assertEquals(20.0, hero.spendable, 0.0)
        assertEquals(1.18, hero.value.perDay, 0.0)
        assertTrue(hero.value.limitedByBalance)
    }

    @Test
    fun `an overspent budget gives zero per day`() {
        val hero = buildHomeReport(input(data(transactions = listOf(expense(350.0))))).hero as Hero.Daily
        assertEquals(0.0, hero.value.perDay, 0.0)
        assertTrue(hero.value.overspent)
    }

    @Test
    fun `running month without a budget asks for one`() {
        val hero = buildHomeReport(input(data(budgets = emptyMap(), transactions = listOf(expense(100.0))))).hero
        assertEquals(Hero.NeedsBudget(spendable = 900.0, spent = 100.0), hero)
    }

    @Test
    fun `a past month shows its summary instead of a daily figure`() {
        val feb = YearMonth.of(2026, 2)
        val income = Transaction(
            id = "i", amount = 2000.0, note = "", dateTimestamp = 0L, categoryId = "salary", walletId = "w1",
            type = TransactionType.INCOME, monthYear = "2026-02"
        )
        val d = data(transactions = listOf(expense(100.0).copy(monthYear = "2026-02"), income), monthYear = "2026-02")
        val report = buildHomeReport(input(d, month = feb))
        assertFalse(report.isRunningMonth)
        assertEquals(Hero.MonthSummary(spent = 100.0, budget = 300.0, income = 2000.0, net = 1900.0), report.hero)
        assertTrue(report.alerts.none { it.kind == AlertKind.OVER_BUDGET || it.kind == AlertKind.PACE })
    }

    @Test
    fun `a future month without budget has a summary without a budget`() {
        val april = YearMonth.of(2026, 4)
        val hero = buildHomeReport(input(data(budgets = emptyMap(), monthYear = "2026-04"), month = april)).hero as Hero.MonthSummary
        assertNull(hero.budget)
        assertEquals(0.0, hero.spent, 0.0)
    }

    @Test
    fun `no wallets means an empty hero`() {
        assertEquals(Hero.Empty, buildHomeReport(input(data(wallets = emptyList()))).hero)
    }

    // ---- strip ------------------------------------------------------------------------------

    @Test
    fun `strip separates spendable, reserved and net worth including loans`() {
        val savings = wallet("vault", savings = true)
        val d = data(wallets = listOf(wallet(), savings))
        val loan = Transaction(
            id = "l", amount = 150.0, note = "", dateTimestamp = 0L, categoryId = "", walletId = "w1",
            type = TransactionType.LOAN_GIVEN, personId = "ana", monthYear = "2026-03"
        )
        val report = buildHomeReport(input(d, reserved = mapOf("vault" to 400.0), loans = listOf(loan)))
        // Wallets: 1000 + 1000 (+ the loan reduced w1 only if it is in the month's transactions; it is not here).
        assertEquals(1600.0, report.strip.spendable, 0.0)
        assertEquals(400.0, report.strip.reserved, 0.0)
        assertEquals(150.0, report.strip.netWorth.owedToYou, 0.0)
        assertEquals(2150.0, report.strip.netWorth.total, 0.0)
    }

    // ---- alerts -----------------------------------------------------------------------------

    private fun alertsFor(spent: Double, budgets: Map<String, Double> = mapOf("food" to 300.0)) =
        buildHomeReport(input(data(transactions = listOf(expense(spent)), budgets = budgets))).alerts

    @Test
    fun `budget alerts start at eighty percent`() {
        assertTrue(alertsFor(239.0).none { it.kind == AlertKind.NEAR_BUDGET || it.kind == AlertKind.OVER_BUDGET })
        val near = alertsFor(240.0).single { it.kind == AlertKind.NEAR_BUDGET }
        assertEquals("Food", near.subject)
        assertEquals(80, near.percent)
        assertEquals(AlertAction.OpenBudgets, near.action)
    }

    @Test
    fun `exactly at the budget is near and above it is over`() {
        assertTrue(alertsFor(300.0).any { it.kind == AlertKind.NEAR_BUDGET })
        val over = alertsFor(301.0).first { it.kind == AlertKind.OVER_BUDGET }
        assertEquals(301.0, over.amount, 0.0)
        assertEquals(300.0, over.limit!!, 0.0)
    }

    @Test
    fun `categories without a budget never alert`() {
        assertTrue(alertsFor(5000.0, budgets = emptyMap()).none { it.kind == AlertKind.NEAR_BUDGET || it.kind == AlertKind.OVER_BUDGET })
    }

    @Test
    fun `pace alert appears only when the projection exceeds the budget`() {
        // Day 15 of 31: 100 spent projects to 206, 200 spent projects to 413.
        assertTrue(alertsFor(100.0).none { it.kind == AlertKind.PACE })
        val pace = alertsFor(200.0).single { it.kind == AlertKind.PACE }
        assertEquals(413.33, pace.amount, 0.0)
        assertEquals(300.0, pace.limit!!, 0.0)
    }

    @Test
    fun `alerts are ordered by importance and capped at three`() {
        val cats = listOf(category("a"), category("b"), category("c"), category("d"))
        val txs = listOf(expense(150.0, "a"), expense(150.0, "b"), expense(150.0, "c"), expense(80.0, "d"))
        val budgets = mapOf("a" to 100.0, "b" to 100.0, "c" to 100.0, "d" to 100.0)
        val alerts = buildHomeReport(input(data(transactions = txs, budgets = budgets, categories = cats))).alerts
        assertEquals(3, alerts.size)
        assertTrue(alerts.all { it.kind == AlertKind.OVER_BUDGET })
    }

    @Test
    fun `an over budget category comes before the pace alert and the gap`() {
        val gap = BalanceGap("w1", YearMonth.of(2026, 1), YearMonth.of(2026, 2), 40.0)
        val alerts = buildHomeReport(input(data(transactions = listOf(expense(350.0))), gaps = listOf(gap))).alerts
        assertEquals(listOf(AlertKind.OVER_BUDGET, AlertKind.PACE, AlertKind.GAP), alerts.map { it.kind })
    }

    @Test
    fun `pending suggestions become an alert and can be reserved`() {
        val pot = SavingPot(id = "p", name = "Trip", walletId = "vault", ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = 50.0)
        val report = buildHomeReport(input(pots = listOf(pot), balances = mapOf("p" to 0.0)))
        val alert = report.alerts.single { it.kind == AlertKind.SUGGESTIONS }
        assertEquals(50.0, alert.amount, 0.0)
        assertEquals(AlertAction.ReserveSuggestions, alert.action)
        assertEquals(1, report.pendingSuggestions.size)
        assertEquals(50.0, report.pendingTotal, 0.0)
    }

    @Test
    fun `an already applied suggestion is not offered again`() {
        val pot = SavingPot(id = "p", name = "Trip", walletId = "vault", ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = 50.0)
        val applied = SavingEntry(potId = "p", amount = 50.0, monthYear = "2026-03", source = EntrySource.SUGGESTION, timestamp = millis(today))
        val report = buildHomeReport(input(pots = listOf(pot), balances = mapOf("p" to 50.0), entries = listOf(applied)))
        assertTrue(report.alerts.none { it.kind == AlertKind.SUGGESTIONS })
        assertTrue(report.pendingSuggestions.isEmpty())
    }

    @Test
    fun `suggestions are not offered for another month`() {
        val pot = SavingPot(id = "p", name = "Trip", walletId = "vault", ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = 50.0)
        val feb = YearMonth.of(2026, 2)
        val report = buildHomeReport(input(data(monthYear = "2026-02"), month = feb, pots = listOf(pot), balances = mapOf("p" to 0.0)))
        assertTrue(report.pendingSuggestions.isEmpty())
    }

    private fun goalPot() = SavingPot(id = "g", name = "Holiday", kind = PotKind.GOAL, targetAmount = 100.0, walletId = "vault")

    @Test
    fun `a goal reached this week is celebrated`() {
        val entry = SavingEntry(potId = "g", amount = 100.0, monthYear = "2026-03", timestamp = millis(today.minusDays(2)))
        val alert = buildHomeReport(input(pots = listOf(goalPot()), balances = mapOf("g" to 100.0), entries = listOf(entry)))
            .alerts.single { it.kind == AlertKind.GOAL_REACHED }
        assertEquals("Holiday", alert.subject)
        assertEquals(AlertAction.OpenSavings, alert.action)
    }

    @Test
    fun `an old or unreached goal is not an alert`() {
        val old = SavingEntry(potId = "g", amount = 100.0, monthYear = "2026-03", timestamp = millis(today.minusDays(10)))
        assertTrue(buildHomeReport(input(pots = listOf(goalPot()), balances = mapOf("g" to 100.0), entries = listOf(old))).alerts.none { it.kind == AlertKind.GOAL_REACHED })
        val recent = SavingEntry(potId = "g", amount = 40.0, monthYear = "2026-03", timestamp = millis(today))
        assertTrue(buildHomeReport(input(pots = listOf(goalPot()), balances = mapOf("g" to 40.0), entries = listOf(recent))).alerts.none { it.kind == AlertKind.GOAL_REACHED })
    }

    @Test
    fun `an untracked difference is an alert per wallet and a wallet badge`() {
        val gaps = listOf(
            BalanceGap("w1", YearMonth.of(2026, 1), YearMonth.of(2026, 2), 40.0),
            BalanceGap("w1", YearMonth.of(2025, 6), YearMonth.of(2025, 9), 10.0)
        )
        val report = buildHomeReport(input(gaps = gaps))
        val alert = report.alerts.single { it.kind == AlertKind.GAP }
        assertEquals(50.0, alert.amount, 0.0)
        assertEquals(AlertAction.OpenWalletHistory("w1"), alert.action)
        assertEquals(50.0, report.wallets.single().gapAmount!!, 0.0)
    }

    // ---- savings, wallets, recent -------------------------------------------------------------

    @Test
    fun `pots show progress and archived pots are left out`() {
        val goal = goalPot()
        val open = SavingPot(id = "o", name = "Buffer", kind = PotKind.OPEN, walletId = "vault", sortOrder = 1)
        val archived = SavingPot(id = "a", name = "Old", walletId = "vault", archived = true)
        val report = buildHomeReport(input(pots = listOf(open, archived, goal), balances = mapOf("g" to 25.0, "o" to 300.0)))
        assertEquals(listOf("g", "o"), report.pots.map { it.pot.id })
        assertEquals(0.25f, report.pots[0].fraction!!, 0.0001f)
        assertNull(report.pots[1].fraction)
        assertEquals(300.0, report.pots[1].balance, 0.0)
    }

    @Test
    fun `every wallet gets a card with reserved money only for savings wallets`() {
        val old = wallet("old", created = LocalDate.of(2026, 5, 1))
        val vault = wallet("vault", savings = true)
        val report = buildHomeReport(input(data(wallets = listOf(wallet(), vault, old)), reserved = mapOf("vault" to 250.0)))
        assertEquals(3, report.wallets.size)
        assertNull(report.wallets.first { it.wallet.id == "w1" }.reserved)
        assertEquals(250.0, report.wallets.first { it.wallet.id == "vault" }.reserved!!, 0.0)
        assertTrue(report.wallets.first { it.wallet.id == "old" }.historical)
        assertFalse(report.wallets.first { it.wallet.id == "w1" }.historical)
    }

    @Test
    fun `recent transactions are limited to five`() {
        val txs = (1..8).map { expense(it.toDouble(), id = "t$it") }
        val report = buildHomeReport(input(data(transactions = txs)))
        assertEquals(listOf("t1", "t2", "t3", "t4", "t5"), report.recent.map { it.id })
    }

    // ---- recurring suggestions -----------------------------------------------------------------

    private fun recurring(id: String, day: Int, amount: Double, type: TransactionType = TransactionType.EXPENSE) =
        com.example.myapplication.data.model.RecurringRule(
            id = id, type = type, amount = amount, walletId = "w1", toWalletId = if (type == TransactionType.TRANSFER) "w2" else null,
            categoryId = "rent", concept = id, dayOfMonth = day, startMonth = "2026-03"
        )

    private fun withRecurring(rules: List<com.example.myapplication.data.model.RecurringRule>, handled: Set<String> = emptySet()) =
        input().copy(recurringRules = rules, handledRecurring = handled)

    @Test
    fun `pending and upcoming recurring expenses reduce what is safe to spend`() {
        val rules = listOf(recurring("rent", 1, 100.0), recurring("gym", 20, 50.0))
        val hero = buildHomeReport(withRecurring(rules)).hero as Hero.Daily
        // Budget 300, nothing spent, 150 still committed -> 150 over 17 days.
        assertEquals(150.0, hero.value.remaining, 0.0)
        assertEquals(8.82, hero.value.perDay, 0.0)
    }

    @Test
    fun `income and transfers never raise or lower the forecast`() {
        val rules = listOf(recurring("salary", 20, 2000.0, TransactionType.INCOME), recurring("save", 25, 100.0, TransactionType.TRANSFER))
        val hero = buildHomeReport(withRecurring(rules)).hero as Hero.Daily
        assertEquals(300.0, hero.value.remaining, 0.0)
    }

    @Test
    fun `a handled occurrence is neither due nor forecast`() {
        val rules = listOf(recurring("rent", 1, 100.0))
        val report = buildHomeReport(withRecurring(rules, setOf("rent|2026-03")))
        assertTrue(report.due.isEmpty())
        assertEquals(0, report.dueCount)
        assertEquals(300.0, (report.hero as Hero.Daily).value.remaining, 0.0)
    }

    @Test
    fun `due items are listed oldest first, capped at three, with the total count`() {
        val rules = (1..5).map { recurring("r$it", it, 10.0).copy(startMonth = "2026-03") }
        val report = buildHomeReport(withRecurring(rules))
        assertEquals(5, report.dueCount)
        assertEquals(listOf("r1", "r2", "r3"), report.due.map { it.rule.id })
    }

    @Test
    fun `another month shows no due items and no forecast`() {
        val rules = listOf(recurring("rent", 1, 100.0))
        val report = buildHomeReport(withRecurring(rules).copy(month = YearMonth.of(2026, 2), data = data(monthYear = "2026-02")))
        assertTrue(report.due.isEmpty())
    }
}
