package com.example.myapplication.data.balance

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class PruneToCheckpointsTest {

    private fun row(month: String, value: Double) = WalletMonthlyConfig("A", month, value)

    private fun ym(s: String) = YearMonth.parse(s)

    private fun income(amount: Double, month: String) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "", walletId = "A",
        type = TransactionType.INCOME, monthYear = month
    )

    private fun nets(vararg txs: Transaction) = groupDeltas(deltasFromTransactions(txs.toList()))["A"].orEmpty()

    @Test
    fun `consistent derived chain keeps only the anchor`() {
        val deltas = nets(income(100.0, "2026-01"), income(50.0, "2026-02"))
        val stored = listOf(row("2026-01", 500.0), row("2026-02", 600.0), row("2026-03", 650.0), row("2026-04", 650.0))
        val result = pruneToCheckpoints("A", ym("2026-01"), stored, deltas)
        assertEquals(listOf(row("2026-01", 500.0)), result.kept)
        assertTrue(result.mismatches.isEmpty())
    }

    @Test
    fun `inconsistent row is kept as a checkpoint so the displayed balance survives`() {
        val deltas = nets(income(100.0, "2026-01"))
        // March was displayed as 900, but the history only explains 600.
        val stored = listOf(row("2026-01", 500.0), row("2026-02", 600.0), row("2026-03", 900.0), row("2026-04", 900.0))
        val result = pruneToCheckpoints("A", ym("2026-01"), stored, deltas)
        assertEquals(listOf(row("2026-01", 500.0), row("2026-03", 900.0)), result.kept)
        assertEquals(1, result.mismatches.size)
        assertEquals(ym("2026-03"), result.mismatches.single().month)
        assertEquals(600.0, result.mismatches.single().computed, 0.0)
        // Every stored value is still reproduced by the kept checkpoints.
        stored.forEach {
            assertEquals(it.initialBalance, openingBalance(result.kept, deltas, ym(it.monthYear))!!, 0.005)
        }
    }

    @Test
    fun `rows before the anchor are checked backward`() {
        val deltas = nets(income(100.0, "2025-11"), income(30.0, "2025-12"))
        val stored = listOf(row("2025-11", 370.0), row("2025-12", 470.0), row("2026-01", 500.0))
        val result = pruneToCheckpoints("A", ym("2026-01"), stored, deltas)
        assertEquals(listOf(row("2026-01", 500.0)), result.kept)
        stored.forEach {
            assertEquals(it.initialBalance, openingBalance(result.kept, deltas, ym(it.monthYear))!!, 0.005)
        }
    }

    @Test
    fun `missing anchor row falls back to the oldest stored row`() {
        val deltas = nets(income(100.0, "2026-02"))
        val stored = listOf(row("2026-02", 300.0), row("2026-03", 400.0))
        val result = pruneToCheckpoints("A", ym("2026-01"), stored, deltas)
        assertEquals(listOf(row("2026-02", 300.0)), result.kept)
        assertTrue(result.mismatches.isEmpty())
    }

    @Test
    fun `no rows gives nothing and other wallets are ignored`() {
        assertEquals(PrunedCheckpoints(emptyList(), emptyList()), pruneToCheckpoints("A", ym("2026-01"), emptyList(), emptyMap()))
        val other = listOf(WalletMonthlyConfig("B", "2026-01", 1.0))
        assertTrue(pruneToCheckpoints("A", ym("2026-01"), other, emptyMap()).kept.isEmpty())
    }

    @Test
    fun `pruning its own output changes nothing`() {
        val deltas = nets(income(100.0, "2026-01"))
        val stored = listOf(row("2026-01", 500.0), row("2026-02", 600.0), row("2026-03", 900.0), row("2026-04", 905.0))
        val once = pruneToCheckpoints("A", ym("2026-01"), stored, deltas)
        val twice = pruneToCheckpoints("A", ym("2026-01"), once.kept, deltas)
        assertEquals(once.kept, twice.kept)
        // The kept rows are the checkpoints themselves, so they are reported as mismatches again but not dropped.
        assertEquals(once.mismatches, twice.mismatches)
    }

    @Test
    fun `backup helper prunes every wallet and leaves unknown wallets alone`() {
        val wallets = listOf(
            com.example.myapplication.data.model.Wallet(
                id = "A", name = "A", colorHex = "#000000", iconName = "Wallet",
                creationTimestamp = java.time.LocalDate.of(2026, 1, 15).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
            )
        )
        val stored = listOf(row("2026-01", 500.0), row("2026-02", 600.0), WalletMonthlyConfig("ghost", "2026-01", 9.0))
        val pruned = pruneAllToCheckpoints(wallets, stored, listOf(income(100.0, "2026-01")), java.time.ZoneOffset.UTC)
        assertEquals(listOf(row("2026-01", 500.0), WalletMonthlyConfig("ghost", "2026-01", 9.0)), pruned)
    }
}
