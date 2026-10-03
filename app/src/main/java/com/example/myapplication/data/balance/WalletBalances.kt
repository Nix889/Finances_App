package com.example.myapplication.data.balance

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.example.myapplication.util.round
import java.time.YearMonth
import kotlin.math.abs

/**
 * Wallet balances computed from user-asserted **checkpoints**, pure (no Android, no database).
 *
 * A checkpoint ([WalletMonthlyConfig]) says "at the start of month M, this wallet held X"; the
 * wallet's creation balance is simply its first checkpoint. Nothing is stored for any other month:
 *
 * - From the nearest checkpoint at or before a month, the opening balance is that value plus the net
 *   of every month in between.
 * - Before the first checkpoint it is derived backward from it.
 * - When the next checkpoint disagrees with the forward value, the difference is a **gap** (an
 *   untracked difference, [balanceGaps]) rather than a hidden plug. A later checkpoint therefore pins
 *   the balance after it: entering older history never moves today's balance.
 *
 * Each step rounds to cents, like the carry-forward chain this replaces.
 */

/** Net effect of all transactions on one wallet in one month (SQL aggregate row). */
data class WalletMonthDelta(val walletId: String, val monthYear: String, val delta: Double)

/** Effect of [tx] on the balance of [walletId]. Mirrors the SQL in `FinanceDao#getWalletMonthDeltas`. */
fun signedEffect(tx: Transaction, walletId: String): Double {
    var effect = 0.0
    if (tx.walletId == walletId) {
        effect += when (tx.type) {
            TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> tx.amount
            TransactionType.EXPENSE, TransactionType.LOAN_GIVEN, TransactionType.TRANSFER -> -tx.amount
        }
    }
    if (tx.toWalletId == walletId) effect += tx.amount
    return effect
}

/** walletId -> (month -> net). Rows with an unreadable month are ignored. */
fun groupDeltas(rows: List<WalletMonthDelta>): Map<String, Map<YearMonth, Double>> =
    rows.mapNotNull { row -> runCatching { YearMonth.parse(row.monthYear) }.getOrNull()?.let { row to it } }
        .groupBy({ it.first.walletId }, { it.second to it.first.delta })
        .mapValues { (_, list) -> list.groupBy({ it.first }, { it.second }).mapValues { (_, d) -> d.sum() } }

private fun monthOf(config: WalletMonthlyConfig): YearMonth = YearMonth.parse(config.monthYear)

/**
 * Opening balance of [month] for one wallet from its [checkpoints] and monthly nets [deltas].
 * Null when the wallet has no checkpoint (its balance is unknown).
 */
fun openingBalance(
    checkpoints: List<WalletMonthlyConfig>,
    deltas: Map<YearMonth, Double>,
    month: YearMonth
): Double? {
    if (checkpoints.isEmpty()) return null
    val sorted = checkpoints.sortedBy { monthOf(it) }
    val before = sorted.lastOrNull { monthOf(it) <= month }
    if (before != null) {
        var balance = before.initialBalance
        var m = monthOf(before)
        while (m < month) {
            balance = (balance + (deltas[m] ?: 0.0)).round()
            m = m.plusMonths(1)
        }
        return balance.round()
    }
    val first = sorted.first()
    var balance = first.initialBalance
    var m = monthOf(first).minusMonths(1)
    while (m >= month) {
        balance = (balance - (deltas[m] ?: 0.0)).round()
        m = m.minusMonths(1)
    }
    return balance.round()
}

/** Computed opening balance of [month] for every wallet that has a checkpoint, in the shape `MonthlyData` expects. */
fun openingBalances(
    wallets: List<Wallet>,
    checkpoints: List<WalletMonthlyConfig>,
    deltas: List<WalletMonthDelta>,
    month: YearMonth
): List<WalletMonthlyConfig> {
    val byWallet = checkpoints.groupBy { it.walletId }
    val nets = groupDeltas(deltas)
    return wallets.mapNotNull { wallet ->
        val opening = openingBalance(byWallet[wallet.id].orEmpty(), nets[wallet.id].orEmpty(), month) ?: return@mapNotNull null
        WalletMonthlyConfig(wallet.id, month.toString(), opening)
    }
}

/**
 * Untracked difference between two consecutive checkpoints of a wallet: the later checkpoint's value
 * minus what the earlier one plus the recorded transactions would give. Positive = more money than
 * the history explains. It becomes visible at the start of [to].
 */
data class BalanceGap(val walletId: String, val from: YearMonth, val to: YearMonth, val amount: Double)

/** Gaps (non-zero only) between consecutive checkpoints of every wallet, oldest first per wallet. */
fun balanceGaps(checkpoints: List<WalletMonthlyConfig>, deltas: List<WalletMonthDelta>): List<BalanceGap> {
    val nets = groupDeltas(deltas)
    return checkpoints.groupBy { it.walletId }.flatMap { (walletId, list) ->
        val sorted = list.sortedBy { monthOf(it) }
        sorted.zipWithNext().mapNotNull { (a, b) ->
            val expected = openingBalance(listOf(a), nets[walletId].orEmpty(), monthOf(b))!!
            val amount = (b.initialBalance - expected).round()
            if (abs(amount) < 0.005) null else BalanceGap(walletId, monthOf(a), monthOf(b), amount)
        }
    }
}

/** walletId -> untracked difference that appears at the start of [month] (gaps ending there). */
fun gapsEntering(gaps: List<BalanceGap>, month: YearMonth): Map<String, Double> =
    gaps.filter { it.to == month }.groupBy { it.walletId }.mapValues { (_, g) -> g.sumOf { it.amount }.round() }

/** A stored row the audit kept because it disagreed with the computed value. */
data class CheckpointMismatch(val walletId: String, val month: YearMonth, val stored: Double, val computed: Double)

data class PrunedCheckpoints(val kept: List<WalletMonthlyConfig>, val mismatches: List<CheckpointMismatch>)

/**
 * Turns the old derived month rows of one wallet into checkpoints without changing any balance it
 * displayed: keeps the anchor row (the row of [anchorMonth], or the oldest row if that one is
 * missing), then walks the other rows oldest first and keeps one only when its stored value differs
 * from what the checkpoints so far compute. Consistent rows are dropped; the kept mismatches become
 * visible gaps. Running it on its own output changes nothing.
 */
fun pruneToCheckpoints(
    walletId: String,
    anchorMonth: YearMonth,
    stored: List<WalletMonthlyConfig>,
    deltas: Map<YearMonth, Double>
): PrunedCheckpoints {
    val rows = stored.filter { it.walletId == walletId }.sortedBy { monthOf(it) }
    if (rows.isEmpty()) return PrunedCheckpoints(emptyList(), emptyList())
    val anchor = rows.firstOrNull { monthOf(it) == anchorMonth } ?: rows.first()
    val kept = mutableListOf(anchor)
    val mismatches = mutableListOf<CheckpointMismatch>()
    for (row in rows) {
        if (row === anchor) continue
        val computed = openingBalance(kept, deltas, monthOf(row))!!
        if (abs(row.initialBalance - computed) > 0.005) {
            kept += row
            mismatches += CheckpointMismatch(walletId, monthOf(row), row.initialBalance, computed)
        }
    }
    return PrunedCheckpoints(kept.sortedBy { monthOf(it) }, mismatches)
}

/** The same per-wallet, per-month nets the database aggregate produces, built from a list (backups, tests). */
fun deltasFromTransactions(transactions: List<Transaction>): List<WalletMonthDelta> {
    val sums = LinkedHashMap<Pair<String, String>, Double>()
    fun add(walletId: String, monthYear: String, amount: Double) {
        sums.merge(walletId to monthYear, amount) { a, b -> a + b }
    }
    transactions.forEach { tx ->
        val own = when (tx.type) {
            TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> tx.amount
            TransactionType.EXPENSE, TransactionType.LOAN_GIVEN, TransactionType.TRANSFER -> -tx.amount
        }
        add(tx.walletId, tx.monthYear, own)
        tx.toWalletId?.let { add(it, tx.monthYear, tx.amount) }
    }
    return sums.map { (key, delta) -> WalletMonthDelta(key.first, key.second, delta.round()) }
}

/** The month a wallet was created in, which is where its first checkpoint (creation balance) lives. */
fun anchorMonthOf(wallet: Wallet, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): YearMonth =
    YearMonth.from(java.time.Instant.ofEpochMilli(wallet.creationTimestamp).atZone(zone))

/** [pruneToCheckpoints] for every wallet at once; used when a pre-v4 backup is restored. */
fun pruneAllToCheckpoints(
    wallets: List<Wallet>,
    stored: List<WalletMonthlyConfig>,
    transactions: List<Transaction>,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
): List<WalletMonthlyConfig> {
    val nets = groupDeltas(deltasFromTransactions(transactions))
    val knownIds = wallets.map { it.id }.toSet()
    val kept = wallets.flatMap { w ->
        pruneToCheckpoints(w.id, anchorMonthOf(w, zone), stored, nets[w.id].orEmpty()).kept
    }
    // Rows of wallets that are not in the file cannot be audited; keep them untouched.
    return kept + stored.filter { it.walletId !in knownIds }
}
