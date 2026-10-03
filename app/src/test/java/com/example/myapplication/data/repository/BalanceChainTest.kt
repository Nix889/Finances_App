package com.example.myapplication.data.repository

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class BalanceChainTest {

    private fun tx(
        amount: Double,
        type: TransactionType,
        month: String,
        walletId: String = "A",
        categoryId: String = "cat",
        toWalletId: String? = null
    ) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = categoryId, toWalletId = toWalletId,
        walletId = walletId, type = type, monthYear = month
    )

    private val jan = YearMonth.of(2026, 1)

    // ---- applyDelta / applyDeltaInverse -----------------------------------------------------

    @Test
    fun `delta applies income, expense and loans with the right sign`() {
        val txs = listOf(
            tx(100.0, TransactionType.INCOME, "2026-01"),
            tx(30.0, TransactionType.EXPENSE, "2026-01"),
            tx(10.0, TransactionType.LOAN_GIVEN, "2026-01"),
            tx(5.0, TransactionType.LOAN_TAKEN, "2026-01")
        )
        assertEquals(165.0, applyDelta(100.0, "A", txs), 0.0)
    }

    @Test
    fun `transfer moves money between wallets`() {
        val t = tx(40.0, TransactionType.TRANSFER, "2026-01", walletId = "A", toWalletId = "B")
        assertEquals(60.0, applyDelta(100.0, "A", listOf(t)), 0.0)
        assertEquals(40.0, applyDelta(0.0, "B", listOf(t)), 0.0)
    }

    @Test
    fun `inverse undoes delta`() {
        val txs = listOf(
            tx(100.0, TransactionType.INCOME, "2026-01"),
            tx(30.0, TransactionType.EXPENSE, "2026-01"),
            tx(40.0, TransactionType.TRANSFER, "2026-01", walletId = "A", toWalletId = "B")
        )
        val after = applyDelta(50.0, "A", txs)
        assertEquals(50.0, applyDeltaInverse(after, "A", txs), 0.0)
    }

    @Test
    fun `transactions of other wallets are ignored`() {
        assertEquals(100.0, applyDelta(100.0, "A", listOf(tx(50.0, TransactionType.EXPENSE, "2026-01", walletId = "B"))), 0.0)
    }

    // ---- forward chain ----------------------------------------------------------------------

    @Test
    fun `forward chain carries each month's net effect into the next opening balance`() {
        val txs = listOf(
            tx(20.0, TransactionType.EXPENSE, "2026-01"),
            tx(50.0, TransactionType.INCOME, "2026-02")
        )
        val result = forwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2026, 4))
        assertEquals(listOf(YearMonth.of(2026, 2), YearMonth.of(2026, 3), YearMonth.of(2026, 4)), result.keys.toList())
        assertEquals(80.0, result[YearMonth.of(2026, 2)]!!, 0.0)
        assertEquals(130.0, result[YearMonth.of(2026, 3)]!!, 0.0)
        assertEquals(130.0, result[YearMonth.of(2026, 4)]!!, 0.0)
    }

    @Test
    fun `forward chain with no later months is empty`() {
        assertTrue(forwardOpeningBalances("A", jan, 100.0, emptyList(), jan).isEmpty())
    }

    @Test
    fun `forward chain is deterministic when recomputed (idempotent)`() {
        val txs = listOf(tx(33.33, TransactionType.EXPENSE, "2026-01"), tx(10.1, TransactionType.INCOME, "2026-02"))
        val first = forwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2026, 6))
        val second = forwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2026, 6))
        assertEquals(first, second)
    }

    @Test
    fun `starting from a later base gives the same values as the full chain`() {
        val txs = listOf(
            tx(20.0, TransactionType.EXPENSE, "2026-01"),
            tx(50.0, TransactionType.INCOME, "2026-02"),
            tx(5.0, TransactionType.EXPENSE, "2026-03")
        )
        val full = forwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2026, 5))
        val feb = YearMonth.of(2026, 2)
        val partial = forwardOpeningBalances("A", feb, full[feb]!!, txs.filter { it.monthYear >= "2026-02" }, YearMonth.of(2026, 5))
        partial.forEach { (month, value) -> assertEquals(full[month]!!, value, 0.0) }
    }

    @Test
    fun `cent rounding does not drift over a long chain`() {
        val txs = (1..12).map { m -> tx(0.1, TransactionType.EXPENSE, "2026-%02d".format(m)) }
        val result = forwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2027, 1))
        assertEquals(98.8, result[YearMonth.of(2027, 1)]!!, 1e-9)
    }

    // ---- backward chain (backdated before wallet creation) ----------------------------------

    @Test
    fun `backward chain derives earlier openings from the anchor`() {
        val txs = listOf(
            tx(30.0, TransactionType.INCOME, "2025-11"),
            tx(10.0, TransactionType.EXPENSE, "2025-12")
        )
        val result = backwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2025, 11))
        // opening(Dec) = opening(Jan) - net(Dec) = 100 + 10; opening(Nov) = 110 - 30
        assertEquals(110.0, result[YearMonth.of(2025, 12)]!!, 0.0)
        assertEquals(80.0, result[YearMonth.of(2025, 11)]!!, 0.0)
    }

    @Test
    fun `backward then forward round trips`() {
        val txs = listOf(tx(30.0, TransactionType.INCOME, "2025-12"))
        val back = backwardOpeningBalances("A", jan, 100.0, txs, YearMonth.of(2025, 12))
        val dec = YearMonth.of(2025, 12)
        val forward = forwardOpeningBalances("A", dec, back[dec]!!, txs, jan)
        assertEquals(100.0, forward[jan]!!, 0.0)
    }
}
