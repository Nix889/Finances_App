package com.example.myapplication.data.balance

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.random.Random

class BalanceTimelineTest {

    private fun cp(wallet: String, month: String, value: Double) = WalletMonthlyConfig(wallet, month, value)

    private fun tx(type: TransactionType, amount: Double, month: String, wallet: String = "A") = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "", walletId = wallet, type = type, monthYear = month
    )

    private fun timeline(checkpoints: List<WalletMonthlyConfig>, vararg txs: Transaction) =
        BalanceTimeline(checkpoints, deltasFromTransactions(txs.toList()))

    // ---- segments ---------------------------------------------------------------------------

    @Test
    fun `a wallet without checkpoints has no segments`() {
        assertTrue(timeline(emptyList()).segments("A").isEmpty())
        assertNull(timeline(emptyList()).firstCheckpointMonth("A"))
    }

    @Test
    fun `one checkpoint gives a single open segment`() {
        val t = timeline(
            listOf(cp("A", "2026-01", 500.0)),
            tx(TransactionType.INCOME, 100.0, "2026-01"),
            tx(TransactionType.EXPENSE, 30.0, "2026-02")
        )
        val s = t.segments("A").single()
        assertEquals(YearMonth.of(2026, 1), s.from)
        assertNull(s.to)
        assertEquals(500.0, s.opening, 0.0)
        assertEquals(70.0, s.recordedNet, 0.0)
        assertEquals(570.0, s.expectedAtEnd, 0.0)
        assertNull(s.asserted)
        assertFalse(s.hasGap)
    }

    @Test
    fun `consecutive checkpoints give a segment with the gap between them`() {
        val t = timeline(
            listOf(cp("A", "2025-01", 300.0), cp("A", "2025-04", 550.0), cp("A", "2026-01", 600.0)),
            tx(TransactionType.INCOME, 100.0, "2025-02"),
            tx(TransactionType.EXPENSE, 20.0, "2025-03"),
            tx(TransactionType.INCOME, 5.0, "2025-07")
        )
        val segments = t.segments("A")
        assertEquals(3, segments.size)

        val first = segments[0]
        assertEquals(YearMonth.of(2025, 4), first.to)
        assertEquals(80.0, first.recordedNet, 0.0)
        assertEquals(380.0, first.expectedAtEnd, 0.0)
        assertEquals(550.0, first.asserted!!, 0.0)
        assertEquals(170.0, first.gap, 0.0)
        assertTrue(first.hasGap)

        val second = segments[1]
        assertEquals(5.0, second.recordedNet, 0.0)
        assertEquals(555.0, second.expectedAtEnd, 0.0)
        assertEquals(45.0, second.gap, 0.0)

        assertNull(segments[2].to)
    }

    @Test
    fun `segments agree with the gap list`() {
        val t = timeline(
            listOf(cp("A", "2025-01", 300.0), cp("A", "2025-04", 550.0)),
            tx(TransactionType.INCOME, 100.0, "2025-02")
        )
        val gap = t.gaps().single()
        assertEquals(gap.amount, t.segments("A").first().gap, 0.0)
    }

    @Test
    fun `wallets are independent`() {
        val t = timeline(
            listOf(cp("A", "2026-01", 10.0), cp("B", "2026-01", 20.0), cp("B", "2026-03", 50.0)),
            tx(TransactionType.INCOME, 5.0, "2026-01", wallet = "A")
        )
        assertEquals(1, t.segments("A").size)
        assertEquals(2, t.segments("B").size)
        assertEquals(30.0, t.segments("B").first().gap, 0.0)
        assertTrue(t.gapsOf("A").isEmpty())
        assertEquals(1, t.gapsOf("B").size)
        assertEquals(YearMonth.of(2026, 1), t.firstCheckpointMonth("B"))
    }

    // ---- settlement -------------------------------------------------------------------------

    @Test
    fun `settlement is an adjustment dated the last instant before the later checkpoint`() {
        val gap = BalanceGap("A", YearMonth.of(2025, 1), YearMonth.of(2025, 4), 170.0)
        val s = planGapSettlement(gap, ZoneOffset.UTC)
        assertEquals(TransactionType.ADJUSTMENT, s.type)
        assertEquals(170.0, s.amount, 0.0)
        assertEquals("A", s.walletId)
        assertEquals("2025-03", s.monthYear)
        val moment = Instant.ofEpochMilli(s.dateTimestamp).atZone(ZoneOffset.UTC)
        assertEquals(2025, moment.year)
        assertEquals(3, moment.monthValue)
        assertEquals(31, moment.dayOfMonth)
        assertEquals(23, moment.hour)
        assertEquals("", s.categoryId)
    }

    @Test
    fun `settlement across a year boundary lands in december`() {
        val gap = BalanceGap("A", YearMonth.of(2025, 6), YearMonth.of(2026, 1), -40.0)
        val s = planGapSettlement(gap, ZoneOffset.UTC)
        assertEquals(-40.0, s.amount, 0.0)
        assertEquals("2025-12", s.monthYear)
        assertEquals(31, Instant.ofEpochMilli(s.dateTimestamp).atZone(ZoneOffset.UTC).dayOfMonth)
    }

    @Test
    fun `settlement date follows the time zone`() {
        val zone = ZoneId.of("America/New_York")
        val s = planGapSettlement(BalanceGap("A", YearMonth.of(2026, 1), YearMonth.of(2026, 4), 1.0), zone)
        val local = Instant.ofEpochMilli(s.dateTimestamp).atZone(zone)
        assertEquals(3, local.monthValue)
        assertEquals(31, local.dayOfMonth)
    }

    @Test
    fun `adding the planned settlement closes the gap for random histories`() {
        repeat(200) { seed ->
            val random = Random(seed)
            val start = YearMonth.of(2024, 1).plusMonths(random.nextLong(0, 12))
            val end = start.plusMonths(random.nextLong(1, 18))
            val txs = List(random.nextInt(0, 25)) {
                val month = start.plusMonths(random.nextLong(0, (end.year * 12 + end.monthValue - start.year * 12 - start.monthValue).toLong()))
                tx(
                    if (random.nextBoolean()) TransactionType.INCOME else TransactionType.EXPENSE,
                    random.nextInt(1, 50_000) / 100.0, month.toString()
                )
            }
            val checkpoints = listOf(
                cp("A", start.toString(), random.nextInt(0, 100_000) / 100.0),
                cp("A", end.toString(), random.nextInt(0, 100_000) / 100.0)
            )
            val before = BalanceTimeline(checkpoints, deltasFromTransactions(txs))
            val gap = before.gaps().firstOrNull() ?: return@repeat

            val settlement = planGapSettlement(gap, ZoneOffset.UTC)
            val after = BalanceTimeline(checkpoints, deltasFromTransactions(txs + settlement))
            assertTrue("seed $seed", after.gaps().isEmpty())
            // The later checkpoint still pins everything after it.
            assertEquals(checkpoints[1].initialBalance, after.opening("A", end)!!, 0.005)
        }
    }

    // ---- impact of checkpoint changes ---------------------------------------------------------

    @Test
    fun `a checkpoint before the first one never changes the current balance`() {
        val t = timeline(listOf(cp("A", "2026-01", 500.0)), tx(TransactionType.INCOME, 100.0, "2026-02"))
        val impact = checkpointImpact(t, "A", YearMonth.of(2026, 6), set = cp("A", "2025-06", 123.0))
        assertEquals(600.0, impact.before!!, 0.0)
        assertEquals(600.0, impact.after!!, 0.0)
        assertFalse(impact.changesCurrentBalance)
    }

    @Test
    fun `a later checkpoint can change the current balance`() {
        val t = timeline(listOf(cp("A", "2026-01", 500.0)), tx(TransactionType.INCOME, 100.0, "2026-02"))
        val impact = checkpointImpact(t, "A", YearMonth.of(2026, 6), set = cp("A", "2026-04", 1_000.0))
        assertEquals(600.0, impact.before!!, 0.0)
        assertEquals(1_000.0, impact.after!!, 0.0)
        assertTrue(impact.changesCurrentBalance)
    }

    @Test
    fun `replacing the checkpoint of the same month uses the new value`() {
        val t = timeline(listOf(cp("A", "2026-01", 500.0)))
        val impact = checkpointImpact(t, "A", YearMonth.of(2026, 1), set = cp("A", "2026-01", 450.0))
        assertEquals(500.0, impact.before!!, 0.0)
        assertEquals(450.0, impact.after!!, 0.0)
        assertTrue(impact.changesCurrentBalance)
    }

    @Test
    fun `removing a later checkpoint falls back to the earlier one`() {
        val t = timeline(listOf(cp("A", "2026-01", 500.0), cp("A", "2026-04", 800.0)))
        val impact = checkpointImpact(t, "A", YearMonth.of(2026, 6), removeMonth = YearMonth.of(2026, 4))
        assertEquals(800.0, impact.before!!, 0.0)
        assertEquals(500.0, impact.after!!, 0.0)
        assertTrue(impact.changesCurrentBalance)
    }

    @Test
    fun `removing an earlier checkpoint does not move a pinned current balance`() {
        val t = timeline(listOf(cp("A", "2026-01", 500.0), cp("A", "2026-04", 800.0)))
        val impact = checkpointImpact(t, "A", YearMonth.of(2026, 6), removeMonth = YearMonth.of(2026, 1))
        assertFalse(impact.changesCurrentBalance)
    }

    @Test
    fun `impact is unchanged for a wallet without checkpoints`() {
        val impact = checkpointImpact(BalanceTimeline(), "A", YearMonth.of(2026, 6))
        assertNull(impact.before)
        assertNull(impact.after)
        assertFalse(impact.changesCurrentBalance)
    }
}
