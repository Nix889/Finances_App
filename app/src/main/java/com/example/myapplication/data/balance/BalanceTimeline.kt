package com.example.myapplication.data.balance

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.example.myapplication.util.round
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/**
 * Everything the "Balance history" screens need, as plain data: every wallet's balance checkpoints and
 * the monthly net of its transactions. Pure (no Android, no database); the repository emits it.
 */
data class BalanceTimeline(
    val checkpoints: List<WalletMonthlyConfig> = emptyList(),
    val deltas: List<WalletMonthDelta> = emptyList()
) {
    private val nets: Map<String, Map<YearMonth, Double>> by lazy { groupDeltas(deltas) }

    /** The wallet's checkpoints, oldest first. */
    fun checkpointsOf(walletId: String): List<WalletMonthlyConfig> =
        checkpoints.filter { it.walletId == walletId }.sortedBy { YearMonth.parse(it.monthYear) }

    /** Untracked differences between consecutive checkpoints of every wallet. */
    fun gaps(): List<BalanceGap> = balanceGaps(checkpoints, deltas)

    fun gapsOf(walletId: String): List<BalanceGap> = gaps().filter { it.walletId == walletId }

    /** Opening balance of [month] for a wallet, null when it has no checkpoint. */
    fun opening(walletId: String, month: YearMonth): Double? =
        openingBalance(checkpointsOf(walletId), nets[walletId].orEmpty(), month)

    /** First month of the wallet's earliest checkpoint, null when it has none. */
    fun firstCheckpointMonth(walletId: String): YearMonth? =
        checkpointsOf(walletId).firstOrNull()?.let { YearMonth.parse(it.monthYear) }

    /**
     * One segment per consecutive checkpoint pair plus a final open segment from the last checkpoint on.
     * Months before the first checkpoint are not a segment: they are derived backward and unverified.
     */
    fun segments(walletId: String): List<BalanceSegment> {
        val points = checkpointsOf(walletId)
        if (points.isEmpty()) return emptyList()
        val walletNets = nets[walletId].orEmpty()
        fun net(from: YearMonth, toExclusive: YearMonth?): Double {
            var sum = 0.0
            if (toExclusive != null) {
                var m = from
                while (m < toExclusive) {
                    sum += walletNets[m] ?: 0.0
                    m = m.plusMonths(1)
                }
            } else {
                sum = walletNets.filterKeys { it >= from }.values.sum()
            }
            return sum.round()
        }
        val result = mutableListOf<BalanceSegment>()
        for (i in points.indices) {
            val start = points[i]
            val from = YearMonth.parse(start.monthYear)
            val next = points.getOrNull(i + 1)
            val to = next?.let { YearMonth.parse(it.monthYear) }
            val recorded = net(from, to)
            val expected = if (to != null) openingBalance(listOf(start), walletNets, to)!! else (start.initialBalance + recorded).round()
            val asserted = next?.initialBalance
            result += BalanceSegment(
                walletId = walletId,
                from = from,
                to = to,
                opening = start.initialBalance,
                recordedNet = recorded,
                expectedAtEnd = expected,
                asserted = asserted,
                gap = if (asserted != null) (asserted - expected).round() else 0.0
            )
        }
        return result
    }
}

/** A period of a wallet's history between two checkpoints ([to] null = from the last checkpoint on). */
data class BalanceSegment(
    val walletId: String,
    val from: YearMonth,
    val to: YearMonth?,
    /** The checkpoint at [from]. */
    val opening: Double,
    /** Net of the recorded transactions from [from] up to (excluding) [to]. */
    val recordedNet: Double,
    /** What the history explains for the start of [to] (or the current end for an open segment). */
    val expectedAtEnd: Double,
    /** The next checkpoint's value, null for the open segment. */
    val asserted: Double?,
    /** [asserted] minus [expectedAtEnd]; 0 when they agree or the segment is open. */
    val gap: Double
) {
    val hasGap: Boolean get() = abs(gap) >= 0.005
}

/**
 * The ADJUSTMENT that settles [gap]: it carries the gap's signed amount and is dated the last instant of
 * the month before the later checkpoint, so it falls inside the period and the forward balance then
 * equals the checkpoint (the gap becomes 0). ADJUSTMENTs are excluded from income, expense and the
 * savings rate, so settling does not distort statistics.
 */
fun planGapSettlement(gap: BalanceGap, zone: ZoneId = ZoneId.systemDefault()): Transaction {
    val month = gap.to.minusMonths(1)
    val lastInstant = gap.to.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    return Transaction(
        amount = gap.amount.round(),
        note = "Settles the untracked difference between ${gap.from} and ${gap.to}",
        dateTimestamp = lastInstant,
        categoryId = "",
        walletId = gap.walletId,
        type = TransactionType.ADJUSTMENT,
        monthYear = month.toString(),
        concept = "Untracked difference"
    )
}

/** The wallet's opening balance for the current month before and after a checkpoint change. */
data class CheckpointImpact(val before: Double?, val after: Double?) {
    /** True when the change would move the balance shown today. */
    val changesCurrentBalance: Boolean
        get() = when {
            before == null && after == null -> false
            before == null || after == null -> true
            else -> abs(after - before) >= 0.005
        }
}

/**
 * What adding/replacing a checkpoint ([set]) or removing the checkpoint of [removeMonth] would do to the
 * balance of [currentMonth]. A checkpoint before the first one never changes today's balance; a later one can.
 */
fun checkpointImpact(
    timeline: BalanceTimeline,
    walletId: String,
    currentMonth: YearMonth,
    set: WalletMonthlyConfig? = null,
    removeMonth: YearMonth? = null
): CheckpointImpact {
    val existing = timeline.checkpointsOf(walletId)
    val before = timeline.opening(walletId, currentMonth)
    val changed = existing
        .filter { cp ->
            val month = YearMonth.parse(cp.monthYear)
            month != removeMonth && (set == null || month != YearMonth.parse(set.monthYear))
        }
        .let { kept -> if (set != null) kept + set else kept }
    val nets = groupDeltas(timeline.deltas)[walletId].orEmpty()
    return CheckpointImpact(before, openingBalance(changed, nets, currentMonth))
}
