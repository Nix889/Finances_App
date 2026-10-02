package com.example.myapplication.data.savings

import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.PotRuleType
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavingsMathTest {

    private fun pot(
        id: String,
        walletId: String = "S",
        kind: PotKind = PotKind.GOAL,
        target: Double? = 1000.0,
        rule: PotRuleType = PotRuleType.NONE,
        ruleValue: Double = 0.0,
        archived: Boolean = false
    ) = SavingPot(id = id, name = id, kind = kind, targetAmount = target, walletId = walletId, ruleType = rule, ruleValue = ruleValue, archived = archived)

    private fun entry(
        potId: String,
        amount: Double,
        month: String = "2026-03",
        source: EntrySource = EntrySource.ALLOCATION
    ) = SavingEntry(potId = potId, amount = amount, monthYear = month, source = source)

    // ---- balances ---------------------------------------------------------------------------

    @Test
    fun `pot balance is the sum of its entries including withdrawals`() {
        val entries = listOf(entry("a", 100.0), entry("a", 50.5), entry("a", -30.0), entry("b", 999.0))
        assertEquals(120.5, potBalance("a", entries), 0.0)
    }

    @Test
    fun `balances include pots without entries as zero`() {
        val pots = listOf(pot("a"), pot("b"))
        assertEquals(mapOf("a" to 40.0, "b" to 0.0), potBalances(pots, listOf(entry("a", 40.0))))
    }

    @Test
    fun `wallet reserved sums only active pots of that wallet`() {
        val pots = listOf(pot("a"), pot("b"), pot("c", walletId = "OTHER"), pot("d", archived = true))
        val balances = mapOf("a" to 100.0, "b" to 50.0, "c" to 700.0, "d" to 25.0)
        assertEquals(150.0, walletReserved("S", pots, balances), 0.0)
    }

    @Test
    fun `unreserved never goes negative and over-reserved is detected`() {
        assertEquals(300.0, unreserved(1000.0, 700.0), 0.0)
        assertEquals(0.0, unreserved(500.0, 700.0), 0.0)
        assertTrue(isOverReserved(500.0, 700.0))
        assertFalse(isOverReserved(700.0, 700.0))
    }

    @Test
    fun `goal is reached at or above its target, open pots never`() {
        assertTrue(isReached(pot("a", target = 100.0), 100.0))
        assertTrue(isReached(pot("a", target = 100.0), 130.0))
        assertFalse(isReached(pot("a", target = 100.0), 99.99))
        assertFalse(isReached(pot("o", kind = PotKind.OPEN, target = null), 1_000_000.0))
    }

    // ---- outflow guard ----------------------------------------------------------------------

    @Test
    fun `spending the unreserved part is safe`() {
        // balance 1000, reserved 600 -> 400 spendable
        assertEquals(OutflowGuard.Safe, outflowGuard(1000.0, 600.0, 400.0))
        assertEquals(OutflowGuard.Safe, outflowGuard(1000.0, 600.0, 10.0))
    }

    @Test
    fun `spending more than the unreserved part dips into pots`() {
        assertEquals(OutflowGuard.DipsIntoPots(100.0), outflowGuard(1000.0, 600.0, 500.0))
    }

    @Test
    fun `dip is capped at the amount spent`() {
        // Already over-reserved wallet: balance 100, reserved 600; spending 50 can dip at most 50.
        assertEquals(OutflowGuard.DipsIntoPots(50.0), outflowGuard(100.0, 600.0, 50.0))
    }

    @Test
    fun `no pots or zero amount is always safe`() {
        assertEquals(OutflowGuard.Safe, outflowGuard(100.0, 0.0, 500.0))
        assertEquals(OutflowGuard.Safe, outflowGuard(100.0, 50.0, 0.0))
    }

    // ---- proportional split -----------------------------------------------------------------

    @Test
    fun `split follows balances and adds up exactly`() {
        val pots = listOf(pot("a"), pot("b"), pot("c"))
        val result = proportionalSplit(100.0, pots, mapOf("a" to 100.0, "b" to 100.0, "c" to 200.0))
        assertEquals(25.0, result["a"]!!, 0.0)
        assertEquals(25.0, result["b"]!!, 0.0)
        assertEquals(50.0, result["c"]!!, 0.0)
        assertEquals(100.0, result.values.sum(), 0.0)
    }

    @Test
    fun `split is even when every pot is empty and keeps the total despite rounding`() {
        val pots = listOf(pot("a"), pot("b"), pot("c"))
        val result = proportionalSplit(100.0, pots, emptyMap())
        assertEquals(100.0, result.values.sum(), 1e-9)
        assertEquals(33.33, result["a"]!!, 0.0)
        assertEquals(33.34, result["c"]!!, 0.0)
    }

    @Test
    fun `split of nothing is empty`() {
        assertTrue(proportionalSplit(0.0, listOf(pot("a")), emptyMap()).isEmpty())
        assertTrue(proportionalSplit(10.0, emptyList(), emptyMap()).isEmpty())
    }

    // ---- suggestions ------------------------------------------------------------------------

    @Test
    fun `income percent suggestions only appear with an income amount`() {
        val pots = listOf(pot("a", rule = PotRuleType.INCOME_PERCENT, ruleValue = 10.0))
        assertTrue(suggestions(pots, emptyMap(), emptyList(), "2026-03", 500.0).isEmpty())
        val s = suggestions(pots, emptyMap(), emptyList(), "2026-03", 500.0, incomeAmount = 2000.0)
        assertEquals(200.0, s.single().suggested, 0.0)
    }

    @Test
    fun `leftover percent uses available to save`() {
        val pots = listOf(pot("a", rule = PotRuleType.LEFTOVER_PERCENT, ruleValue = 25.0))
        assertEquals(125.0, suggestions(pots, emptyMap(), emptyList(), "2026-03", 500.0).single().suggested, 0.0)
    }

    @Test
    fun `monthly fixed is reduced by what was already applied this month only`() {
        val pots = listOf(pot("a", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 200.0))
        val entries = listOf(
            entry("a", 120.0, month = "2026-03", source = EntrySource.SUGGESTION),
            entry("a", 500.0, month = "2026-03", source = EntrySource.ALLOCATION), // manual, does not count
            entry("a", 200.0, month = "2026-02", source = EntrySource.SUGGESTION) // other month
        )
        val s = suggestions(pots, emptyMap(), entries, "2026-03", 0.0).single()
        assertEquals(200.0, s.suggested, 0.0)
        assertEquals(80.0, s.remaining, 0.0)
    }

    @Test
    fun `fully applied suggestions disappear`() {
        val pots = listOf(pot("a", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 200.0))
        val entries = listOf(entry("a", 200.0, source = EntrySource.SUGGESTION))
        assertTrue(suggestions(pots, emptyMap(), entries, "2026-03", 0.0).isEmpty())
    }

    @Test
    fun `reached, archived and rule-less pots get no suggestion`() {
        val pots = listOf(
            pot("reached", target = 100.0, rule = PotRuleType.MONTHLY_FIXED, ruleValue = 50.0),
            pot("archived", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 50.0, archived = true),
            pot("none"),
            pot("zero", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 0.0)
        )
        assertTrue(suggestions(pots, mapOf("reached" to 100.0), emptyList(), "2026-03", 500.0).isEmpty())
    }

    @Test
    fun `planned savings sums fixed monthly rules of active pots`() {
        val pots = listOf(
            pot("a", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 200.0),
            pot("b", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 50.5),
            pot("c", rule = PotRuleType.INCOME_PERCENT, ruleValue = 10.0),
            pot("d", rule = PotRuleType.MONTHLY_FIXED, ruleValue = 999.0, archived = true)
        )
        assertEquals(250.5, plannedSavings(pots), 0.0)
    }

    // ---- available to save ------------------------------------------------------------------

    @Test
    fun `available to save subtracts only the unspent part of the expense budget`() {
        // spendable 2000, budget 1500, already spent 500 -> remaining 1000 -> 1000 available
        assertEquals(1000.0, availableToSave(2000.0, 1500.0, 500.0), 0.0)
    }

    @Test
    fun `overspent budget does not create negative remaining and result is never negative`() {
        assertEquals(2000.0, availableToSave(2000.0, 1500.0, 1800.0), 0.0)
        assertEquals(0.0, availableToSave(100.0, 1500.0, 0.0), 0.0)
    }

    // ---- spendable total / expenses ----------------------------------------------------------

    @Test
    fun `spendable total counts normal wallets fully and savings wallets minus reserved`() {
        val data = com.example.myapplication.data.model.MonthlyData(
            monthYear = "2026-03",
            wallets = listOf(
                com.example.myapplication.data.model.Wallet("cash", "Cash", "#000", "Wallet", 0L, 0.0, false),
                com.example.myapplication.data.model.Wallet("vault", "Vault", "#000", "Wallet", 0L, 0.0, true)
            ),
            walletConfigs = listOf(
                com.example.myapplication.data.model.WalletMonthlyConfig("cash", "2026-03", 300.0),
                com.example.myapplication.data.model.WalletMonthlyConfig("vault", "2026-03", 1000.0)
            )
        )
        assertEquals(400.0 + 300.0, spendableTotal(data, mapOf("vault" to 600.0)), 0.0)
        // over-reserved savings wallet contributes nothing, never a negative
        assertEquals(300.0, spendableTotal(data, mapOf("vault" to 5000.0)), 0.0)
    }

    @Test
    fun `expenses this month ignore income transfers and loans`() {
        fun tx(type: com.example.myapplication.data.model.TransactionType, amount: Double) = com.example.myapplication.data.model.Transaction(
            amount = amount, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w", type = type, monthYear = "2026-03"
        )
        val data = com.example.myapplication.data.model.MonthlyData(
            monthYear = "2026-03",
            transactions = listOf(
                tx(com.example.myapplication.data.model.TransactionType.EXPENSE, 40.0),
                tx(com.example.myapplication.data.model.TransactionType.EXPENSE, 10.5),
                tx(com.example.myapplication.data.model.TransactionType.INCOME, 999.0),
                tx(com.example.myapplication.data.model.TransactionType.TRANSFER, 50.0),
                tx(com.example.myapplication.data.model.TransactionType.LOAN_GIVEN, 70.0)
            )
        )
        assertEquals(50.5, expensesThisMonth(data), 0.0)
    }
}
