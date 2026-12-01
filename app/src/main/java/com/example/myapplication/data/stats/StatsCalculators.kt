package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.savings.unreserved
import com.example.myapplication.util.round
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.floor

/**
 * Statistics rules, pure (no Android, no database) so they can be unit tested. The input is
 * [StatRow]s, which the database aggregates and [toStatRows] builds from a list of transactions.
 *
 * Accounting rules, defined once here:
 * - **Income** = `INCOME`; **expense** = `EXPENSE`.
 * - Transfers move money between the user's own wallets, so they are never income or expense.
 * - Loans (`LOAN_GIVEN` / `LOAN_TAKEN`) are not spending; they only show in [netWorth].
 * - `ADJUSTMENT` (manual balance corrections) is reported apart as [CashFlow.adjustments], never
 *   inside income, expense or the savings rate.
 * - Saving pot movements are `SavingEntry` rows, not transactions, so they need no rule: a
 *   deposit is a transfer (excluded) and an expense paid from a savings wallet is real spending.
 */

// ---- Cash flow ----------------------------------------------------------------------------------

data class CashFlow(val income: Double, val expense: Double, val adjustments: Double) {
    /** Income minus expense. */
    val net: Double get() = (income - expense).round()

    /** Share of income that was not spent (can be negative); null when there was no income. */
    val savingsRate: Double? get() = if (income > 0.0) net / income else null
}

fun cashFlow(rows: List<StatRow>): CashFlow {
    var income = 0.0
    var expense = 0.0
    var adjustments = 0.0
    rows.forEach {
        when (it.type) {
            TransactionType.INCOME -> income += it.total
            TransactionType.EXPENSE -> expense += it.total
            TransactionType.ADJUSTMENT -> adjustments += it.total
            TransactionType.TRANSFER, TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> Unit
        }
    }
    return CashFlow(income.round(), expense.round(), adjustments.round())
}

data class MonthCashFlow(val month: YearMonth, val cashFlow: CashFlow)

/** One entry per month in [months] (oldest first); months without transactions are zeros, not gaps. */
fun monthlyCashFlow(rows: List<StatRow>, months: List<YearMonth>): List<MonthCashFlow> {
    val byMonth = rows.groupBy { it.monthYear }
    return months.map { MonthCashFlow(it, cashFlow(byMonth[it.toString()].orEmpty())) }
}

// ---- Breakdowns ---------------------------------------------------------------------------------

data class CategoryTotal(val categoryId: String, val total: Double, val share: Double)

data class SubcategoryTotal(val categoryId: String, val subCategoryId: String?, val total: Double, val share: Double)

/** Spending per category, biggest first; [CategoryTotal.share] is the fraction of all spending. */
fun categoryBreakdown(rows: List<StatRow>): List<CategoryTotal> {
    val totals = rows.filter { it.type == TransactionType.EXPENSE }
        .groupBy { it.categoryId }
        .mapValues { (_, list) -> list.sumOf { it.total }.round() }
        .filterValues { it != 0.0 }
    val sum = totals.values.sum()
    return totals.entries
        .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
        .map { CategoryTotal(it.key, it.value, if (sum > 0.0) it.value / sum else 0.0) }
}

/** Spending per category + subcategory (a null subcategory is the category's "General"), biggest first. */
fun subcategoryBreakdown(rows: List<StatRow>): List<SubcategoryTotal> {
    val totals = rows.filter { it.type == TransactionType.EXPENSE }
        .groupBy { it.categoryId to it.subCategoryId }
        .mapValues { (_, list) -> list.sumOf { it.total }.round() }
        .filterValues { it != 0.0 }
    val sum = totals.values.sum()
    return totals.entries
        .sortedWith(
            compareByDescending<Map.Entry<Pair<String, String?>, Double>> { it.value }
                .thenBy { it.key.first }.thenBy { it.key.second.orEmpty() }
        )
        .map { SubcategoryTotal(it.key.first, it.key.second, it.value, if (sum > 0.0) it.value / sum else 0.0) }
}

/**
 * Whole percentages for [shares] that add up to exactly 100 (largest-remainder method), so a legend
 * never shows 99% or 101%. All zeros when there is nothing to split.
 */
fun roundedPercentages(shares: List<Double>): List<Int> {
    val sum = shares.sum()
    if (shares.isEmpty() || sum <= 0.0) return List(shares.size) { 0 }
    val exact = shares.map { it / sum * 100.0 }
    val result = exact.map { floor(it + 1e-9).toInt() }.toMutableList()
    val remaining = 100 - result.sum()
    exact.indices
        .sortedByDescending { exact[it] - result[it] }
        .take(remaining.coerceAtLeast(0))
        .forEach { result[it]++ }
    return result
}

// ---- Comparison ---------------------------------------------------------------------------------

/** A figure in two periods. [changePercent] is null when [previous] is 0 (a percentage would be meaningless). */
data class Delta(val current: Double, val previous: Double) {
    val change: Double get() = (current - previous).round()
    val changePercent: Double? get() = if (previous != 0.0) (current - previous) / abs(previous) * 100.0 else null
}

data class PeriodComparison(val income: Delta, val expense: Delta, val net: Delta)

fun periodComparison(current: CashFlow, previous: CashFlow): PeriodComparison = PeriodComparison(
    income = Delta(current.income, previous.income),
    expense = Delta(current.expense, previous.expense),
    net = Delta(current.net, previous.net)
)

data class CategoryDelta(val categoryId: String, val delta: Delta)

/** Per-category spending change, biggest absolute change first; categories present in only one period count as 0 in the other. */
fun categoryDeltas(current: List<CategoryTotal>, previous: List<CategoryTotal>): List<CategoryDelta> {
    val cur = current.associate { it.categoryId to it.total }
    val prev = previous.associate { it.categoryId to it.total }
    return (cur.keys + prev.keys)
        .map { CategoryDelta(it, Delta(cur[it] ?: 0.0, prev[it] ?: 0.0)) }
        .sortedWith(compareByDescending<CategoryDelta> { abs(it.delta.change) }.thenBy { it.categoryId })
}

// ---- Pace and safe-to-spend (current month only) ------------------------------------------------

data class MonthPace(
    val daysElapsed: Int,
    val daysInMonth: Int,
    /** Where spending would be if the budget were used evenly across the month. */
    val expectedSpentByNow: Double,
    /** Spending at the current daily rate carried to the end of the month. */
    val projectedMonthEnd: Double,
    val onTrack: Boolean
)

/**
 * How spending so far compares with the budget. Null when there is no budget, or [today] is not in
 * [month] (pace only makes sense while a month is running).
 */
fun monthPace(budget: Double, spentSoFar: Double, today: LocalDate, month: YearMonth): MonthPace? {
    if (budget <= 0.0 || YearMonth.from(today) != month) return null
    val elapsed = today.dayOfMonth
    val days = month.lengthOfMonth()
    val projected = (spentSoFar / elapsed * days).round()
    return MonthPace(
        daysElapsed = elapsed,
        daysInMonth = days,
        expectedSpentByNow = (budget * elapsed / days).round(),
        projectedMonthEnd = projected,
        onTrack = projected <= budget + 0.004
    )
}

data class SafeToSpend(
    /** What can be spent each remaining day (today included) and still stay inside the budget. */
    val perDay: Double,
    /** Budget left this month after spending and [upcomingRecurring][safeToSpend] (never negative). */
    val remaining: Double,
    /** Days left in the month, today included. */
    val daysLeft: Int,
    /** The budget is already used up. */
    val overspent: Boolean,
    /** The spendable balance, not the budget, is the limit. */
    val limitedByBalance: Boolean
)

/**
 * `min(max(0, budget - spent - upcomingRecurring), max(0, spendable)) / daysLeft`. Null when there is
 * no budget or [today] is not in [month]. Planned pot savings are deliberately not subtracted.
 */
fun safeToSpend(
    budget: Double,
    spent: Double,
    spendable: Double,
    today: LocalDate,
    month: YearMonth,
    upcomingRecurring: Double = 0.0
): SafeToSpend? {
    if (budget <= 0.0 || YearMonth.from(today) != month) return null
    val remaining = (budget - spent - upcomingRecurring).round()
    val remainingClamped = maxOf(0.0, remaining)
    val usableBalance = maxOf(0.0, spendable)
    val available = minOf(remainingClamped, usableBalance)
    val daysLeft = month.lengthOfMonth() - today.dayOfMonth + 1
    return SafeToSpend(
        perDay = (available / daysLeft).round(),
        remaining = remainingClamped.round(),
        daysLeft = daysLeft,
        overspent = remaining < 0.0,
        limitedByBalance = usableBalance < remainingClamped
    )
}

// ---- Net worth ----------------------------------------------------------------------------------

data class NetWorth(
    /** All wallet balances plus [owedToYou] minus [youOwe]. */
    val total: Double,
    /** Money that can be spent: savings wallets only count the part their pots do not reserve. */
    val spendable: Double,
    /** Reserved for saving pots. */
    val reserved: Double,
    val owedToYou: Double,
    val youOwe: Double
)

/**
 * Net worth from wallet balances and loans. Loans are netted per person (what person A owes you does
 * not cancel what you owe person B). [balances] is walletId -> balance and [reservedByWallet] is
 * walletId -> amount reserved by pots, so any balance source can be plugged in.
 */
/** What [personId] owes you (positive) or what you owe them (negative), rounded to cents; 0 when settled. */
fun personLoanBalance(personId: String, loanTransactions: List<Transaction>): Double =
    loanTransactions.filter { it.personId == personId }
        .sumOf {
            when (it.type) {
                TransactionType.LOAN_GIVEN -> it.amount
                TransactionType.LOAN_TAKEN -> -it.amount
                else -> 0.0
            }
        }.round()

/** What people owe you and what you owe them, netted per person (A owing you does not cancel what you owe B). */
data class LoanPositions(val owedToYou: Double, val youOwe: Double)

fun loanPositions(loanTransactions: List<Transaction>): LoanPositions {
    val perPerson = loanTransactions
        .filter { it.type == TransactionType.LOAN_GIVEN || it.type == TransactionType.LOAN_TAKEN }
        .groupBy { it.personId.orEmpty() }
        .map { (_, list) ->
            list.sumOf { if (it.type == TransactionType.LOAN_GIVEN) it.amount else -it.amount }.round()
        }
    return LoanPositions(
        owedToYou = perPerson.filter { it > 0.0 }.sum().round(),
        youOwe = perPerson.filter { it < 0.0 }.sumOf { -it }.round()
    )
}

fun netWorth(
    wallets: List<Wallet>,
    balances: Map<String, Double>,
    reservedByWallet: Map<String, Double>,
    loanTransactions: List<Transaction>
): NetWorth {
    val walletTotal = wallets.sumOf { balances[it.id] ?: 0.0 }
    val spendable = wallets.sumOf { w ->
        val balance = balances[w.id] ?: 0.0
        if (w.isSavings) unreserved(balance, reservedByWallet[w.id] ?: 0.0) else balance
    }
    val reserved = wallets.filter { it.isSavings }.sumOf { reservedByWallet[it.id] ?: 0.0 }

    val (owedToYou, youOwe) = loanPositions(loanTransactions)

    return NetWorth(
        total = (walletTotal + owedToYou - youOwe).round(),
        spendable = spendable.round(),
        reserved = reserved.round(),
        owedToYou = owedToYou,
        youOwe = youOwe
    )
}
