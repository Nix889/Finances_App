package com.example.myapplication.data.balance

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

class WalletBalancesTest {

    private val jan = YearMonth.of(2026, 1)

    private fun cp(wallet: String, month: String, value: Double) = WalletMonthlyConfig(wallet, month, value)

    private fun tx(
        type: TransactionType,
        amount: Double,
        month: String,
        wallet: String = "A",
        to: String? = null
    ) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "", walletId = wallet,
        type = type, monthYear = month, toWalletId = to
    )

    private fun wallet(id: String) =
        Wallet(id = id, name = id, colorHex = "#000000", iconName = "Wallet", creationTimestamp = 0L)

    private fun nets(vararg txs: Transaction) = groupDeltas(deltasFromTransactions(txs.toList()))

    // ---- signedEffect -----------------------------------------------------------------------

    @Test
    fun `signed effect covers every type and both sides of a transfer`() {
        assertEquals(10.0, signedEffect(tx(TransactionType.INCOME, 10.0, "2026-01"), "A"), 0.0)
        assertEquals(10.0, signedEffect(tx(TransactionType.LOAN_TAKEN, 10.0, "2026-01"), "A"), 0.0)
        assertEquals(10.0, signedEffect(tx(TransactionType.ADJUSTMENT, 10.0, "2026-01"), "A"), 0.0)
        assertEquals(-10.0, signedEffect(tx(TransactionType.EXPENSE, 10.0, "2026-01"), "A"), 0.0)
        assertEquals(-10.0, signedEffect(tx(TransactionType.LOAN_GIVEN, 10.0, "2026-01"), "A"), 0.0)
        val transfer = tx(TransactionType.TRANSFER, 40.0, "2026-01", wallet = "A", to = "B")
        assertEquals(-40.0, signedEffect(transfer, "A"), 0.0)
        assertEquals(40.0, signedEffect(transfer, "B"), 0.0)
        assertEquals(0.0, signedEffect(transfer, "C"), 0.0)
    }

    @Test
    fun `self transfer nets to zero`() {
        val self = tx(TransactionType.TRANSFER, 40.0, "2026-01", wallet = "A", to = "A")
        assertEquals(0.0, signedEffect(self, "A"), 0.0)
        assertEquals(emptyList<WalletMonthDelta>().size, deltasFromTransactions(emptyList()).size)
        assertEquals(0.0, deltasFromTransactions(listOf(self)).single().delta, 0.0)
    }

    @Test
    fun `delta rows match signedEffect summed per wallet and month`() {
        val txs = listOf(
            tx(TransactionType.INCOME, 100.0, "2026-01"),
            tx(TransactionType.EXPENSE, 30.0, "2026-01"),
            tx(TransactionType.TRANSFER, 40.0, "2026-01", to = "B"),
            tx(TransactionType.EXPENSE, 5.0, "2026-02", wallet = "B")
        )
        val rows = deltasFromTransactions(txs)
        for (w in listOf("A", "B")) for (m in listOf("2026-01", "2026-02")) {
            val expected = txs.filter { it.monthYear == m }.sumOf { signedEffect(it, w) }
            val actual = rows.firstOrNull { it.walletId == w && it.monthYear == m }?.delta ?: 0.0
            assertEquals("$w $m", expected, actual, 1e-9)
        }
    }

    // ---- openingBalance ---------------------------------------------------------------------

    @Test
    fun `no checkpoint means unknown`() {
        assertNull(openingBalance(emptyList(), emptyMap(), jan))
    }

    @Test
    fun `single checkpoint carries forward month by month`() {
        val n = nets(
            tx(TransactionType.INCOME, 100.0, "2026-01"),
            tx(TransactionType.EXPENSE, 30.0, "2026-02"),
            tx(TransactionType.TRANSFER, 20.0, "2026-02", to = "B")
        )["A"].orEmpty()
        val checkpoints = listOf(cp("A", "2026-01", 500.0))
        assertEquals(500.0, openingBalance(checkpoints, n, jan)!!, 0.0)
        assertEquals(600.0, openingBalance(checkpoints, n, YearMonth.of(2026, 2))!!, 0.0)
        assertEquals(550.0, openingBalance(checkpoints, n, YearMonth.of(2026, 3))!!, 0.0)
        // Months without activity just keep the balance, however far ahead.
        assertEquals(550.0, openingBalance(checkpoints, n, YearMonth.of(2040, 1))!!, 0.0)
    }

    @Test
    fun `months before the first checkpoint are derived backward`() {
        val n = nets(
            tx(TransactionType.INCOME, 100.0, "2025-11"),
            tx(TransactionType.EXPENSE, 30.0, "2025-12")
        )["A"].orEmpty()
        val checkpoints = listOf(cp("A", "2026-01", 500.0))
        assertEquals(530.0, openingBalance(checkpoints, n, YearMonth.of(2025, 12))!!, 0.0)
        assertEquals(430.0, openingBalance(checkpoints, n, YearMonth.of(2025, 11))!!, 0.0)
        assertEquals(430.0, openingBalance(checkpoints, n, YearMonth.of(2025, 6))!!, 0.0)
    }

    @Test
    fun `rounding noise does not accumulate`() {
        val n = nets(
            tx(TransactionType.EXPENSE, 0.1, "2026-01"),
            tx(TransactionType.EXPENSE, 0.2, "2026-01")
        )["A"].orEmpty()
        assertEquals(99.7, openingBalance(listOf(cp("A", "2026-01", 100.0)), n, YearMonth.of(2026, 2))!!, 0.0)
    }

    @Test
    fun `later checkpoint forces the balance after it`() {
        val n = nets(tx(TransactionType.INCOME, 100.0, "2026-01"))["A"].orEmpty()
        val checkpoints = listOf(cp("A", "2026-01", 500.0), cp("A", "2026-03", 800.0))
        // Forward from January: Feb = 600. March is asserted, so it ignores the forward value.
        assertEquals(600.0, openingBalance(checkpoints, n, YearMonth.of(2026, 2))!!, 0.0)
        assertEquals(800.0, openingBalance(checkpoints, n, YearMonth.of(2026, 3))!!, 0.0)
        assertEquals(800.0, openingBalance(checkpoints, n, YearMonth.of(2026, 7))!!, 0.0)
    }

    @Test
    fun `opening balances only list wallets that have a checkpoint`() {
        val result = openingBalances(
            wallets = listOf(wallet("A"), wallet("B")),
            checkpoints = listOf(cp("A", "2026-01", 10.0)),
            deltas = emptyList(),
            month = jan
        )
        assertEquals(listOf(WalletMonthlyConfig("A", "2026-01", 10.0)), result)
    }

    // ---- gaps -------------------------------------------------------------------------------

    @Test
    fun `no gap when checkpoints agree with the recorded transactions`() {
        val deltas = deltasFromTransactions(listOf(tx(TransactionType.INCOME, 100.0, "2026-01")))
        val gaps = balanceGaps(listOf(cp("A", "2026-01", 500.0), cp("A", "2026-03", 600.0)), deltas)
        assertEquals(emptyList<BalanceGap>(), gaps)
    }

    @Test
    fun `gap is the later checkpoint minus the forward value`() {
        val deltas = deltasFromTransactions(listOf(tx(TransactionType.INCOME, 100.0, "2026-01")))
        val gaps = balanceGaps(listOf(cp("A", "2026-01", 500.0), cp("A", "2026-03", 750.0)), deltas)
        assertEquals(1, gaps.size)
        assertEquals(BalanceGap("A", jan, YearMonth.of(2026, 3), 150.0), gaps.single())
        assertEquals(mapOf("A" to 150.0), gapsEntering(gaps, YearMonth.of(2026, 3)))
        assertEquals(emptyMap<String, Double>(), gapsEntering(gaps, YearMonth.of(2026, 2)))
    }

    @Test
    fun `gaps are per wallet and negative when money is missing`() {
        val deltas = deltasFromTransactions(listOf(tx(TransactionType.EXPENSE, 10.0, "2026-01", wallet = "B")))
        val gaps = balanceGaps(
            listOf(cp("A", "2026-01", 1.0), cp("B", "2026-01", 100.0), cp("B", "2026-02", 50.0)),
            deltas
        )
        assertEquals(listOf(BalanceGap("B", jan, YearMonth.of(2026, 2), -40.0)), gaps)
    }

    @Test
    fun `entering older history never moves the balance after the anchor`() {
        val anchor = listOf(cp("A", "2026-06", 1000.0))
        val before = openingBalance(anchor, nets(tx(TransactionType.EXPENSE, 20.0, "2026-06"))["A"].orEmpty(), YearMonth.of(2026, 9))!!
        val withHistory = nets(
            tx(TransactionType.EXPENSE, 20.0, "2026-06"),
            tx(TransactionType.EXPENSE, 999.0, "2025-03"),
            tx(TransactionType.INCOME, 5000.0, "2024-11")
        )["A"].orEmpty()
        assertEquals(before, openingBalance(anchor, withHistory, YearMonth.of(2026, 9))!!, 0.0)
    }
}
