package com.example.myapplication.data.home

import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.recurring.DueOccurrence
import com.example.myapplication.data.recurring.expectedRecurringExpenses
import com.example.myapplication.data.recurring.pendingOccurrences
import com.example.myapplication.data.savings.PotSuggestion
import com.example.myapplication.data.savings.availableToSave
import com.example.myapplication.data.savings.expensesThisMonth
import com.example.myapplication.data.savings.isReached
import com.example.myapplication.data.savings.suggestions
import com.example.myapplication.data.stats.MonthPace
import com.example.myapplication.data.stats.NetWorth
import com.example.myapplication.data.stats.SafeToSpend
import com.example.myapplication.data.stats.cashFlow
import com.example.myapplication.data.stats.monthPace
import com.example.myapplication.data.stats.netWorth
import com.example.myapplication.data.stats.safeToSpend
import com.example.myapplication.data.stats.toStatRows
import com.example.myapplication.util.round
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Everything the dashboard needs, as plain data, so the whole report can be unit tested. */
data class HomeInput(
    /** The month on screen. */
    val month: YearMonth,
    val today: LocalDate,
    val data: MonthlyData,
    val reservedByWallet: Map<String, Double>,
    val loans: List<Transaction>,
    val pots: List<SavingPot>,
    val potBalances: Map<String, Double>,
    val entries: List<SavingEntry>,
    val gaps: List<BalanceGap>,
    val zone: ZoneId = ZoneId.systemDefault(),
    /** Fixed monthly amounts of active pots, for the budget-copy prompt. */
    val plannedSavings: Double = 0.0,
    val recurringRules: List<RecurringRule> = emptyList(),
    /** Keys of recurring occurrences already added or skipped. */
    val handledRecurring: Set<String> = emptySet()
)

sealed interface Hero {
    /** No wallet yet. */
    data object Empty : Hero

    /** The running month with a budget: what can be spent each remaining day. */
    data class Daily(
        val value: SafeToSpend,
        val pace: MonthPace?,
        val budget: Double,
        val spent: Double,
        val spendable: Double
    ) : Hero

    /** The running month without any budget. */
    data class NeedsBudget(val spendable: Double, val spent: Double) : Hero

    /** A past or future month: how it went (or is planned to go). */
    data class MonthSummary(val spent: Double, val budget: Double?, val income: Double, val net: Double) : Hero
}

data class BalanceStrip(val spendable: Double, val reserved: Double, val netWorth: NetWorth)

enum class AlertKind { OVER_BUDGET, PACE, NEAR_BUDGET, SUGGESTIONS, GOAL_REACHED, GAP }

sealed interface AlertAction {
    data object OpenBudgets : AlertAction
    data object OpenSavings : AlertAction
    data object ReserveSuggestions : AlertAction
    data class OpenWalletHistory(val walletId: String) : AlertAction
}

/**
 * One dashboard alert. [subject] is the category, pot or wallet it is about ("" for the whole month),
 * [amount] the main figure (spent, projected spend, amount to reserve, gap) and [limit] the figure it
 * is compared with (budget); [percent] is spent / budget for the budget alerts.
 */
data class Alert(
    val kind: AlertKind,
    val subject: String,
    val amount: Double,
    val limit: Double? = null,
    val percent: Int? = null,
    val action: AlertAction
)

data class PotProgress(val pot: SavingPot, val balance: Double, val target: Double?, val fraction: Float?)

data class WalletCard(
    val wallet: Wallet,
    val balance: Double,
    /** Reserved for pots, null for wallets that are not savings wallets. */
    val reserved: Double?,
    /** The month on screen is before the wallet existed. */
    val historical: Boolean,
    /** Sum of the wallet's unsettled untracked differences, null when none. */
    val gapAmount: Double?
)

data class HomeReport(
    val month: YearMonth,
    val isRunningMonth: Boolean,
    val hero: Hero,
    val strip: BalanceStrip,
    val alerts: List<Alert>,
    val pots: List<PotProgress>,
    val pendingSuggestions: List<PotSuggestion>,
    val wallets: List<WalletCard>,
    val recent: List<Transaction>,
    /** The month's total expense budget and the planned savings (shown in the budget-copy prompt). */
    val expenseBudget: Double = 0.0,
    val plannedSavings: Double = 0.0,
    /** Up to three recurring occurrences waiting for the user's decision, oldest first. */
    val due: List<DueOccurrence> = emptyList(),
    /** How many are waiting in total (more than [due] shows). */
    val dueCount: Int = 0,
    /** Names for the recent transactions. */
    val categories: List<com.example.myapplication.data.model.Category> = emptyList(),
    val subcategories: List<com.example.myapplication.data.model.Subcategory> = emptyList()
) {
    val pendingTotal: Double get() = pendingSuggestions.sumOf { it.remaining }.round()
}

private const val MAX_ALERTS = 3
private const val NEAR_BUDGET = 0.8
private const val GOAL_RECENT_DAYS = 7L
private const val RECENT_COUNT = 5
private const val MAX_DUE = 3

fun buildHomeReport(input: HomeInput): HomeReport {
    val data = input.data
    val running = input.month == YearMonth.from(input.today)
    val balances = data.wallets.associate { it.id to data.getWalletBalance(it.id) }
    // The balances above are those at the end of the month on screen, so loans made later do not count yet.
    val endOfMonth = input.month.plusMonths(1).atDay(1).atStartOfDay(input.zone).toInstant().toEpochMilli()
    val worth = netWorth(data.wallets, balances, input.reservedByWallet, input.loans.filter { it.dateTimestamp < endOfMonth })
    val strip = BalanceStrip(worth.spendable, worth.reserved, worth)

    val budget = data.getTotalExpenseBudget()
    val spent = expensesThisMonth(data)
    val pace = if (running) monthPace(budget, spent, input.today, input.month) else null

    val expectedRecurring = if (running) {
        expectedRecurringExpenses(input.recurringRules, input.handledRecurring, input.today, input.month)
    } else 0.0
    val pendingRecurring = if (running) pendingOccurrences(input.recurringRules, input.handledRecurring, input.today) else emptyList()

    val hero: Hero = when {
        data.wallets.isEmpty() -> Hero.Empty
        running && budget > 0.0 -> {
            val safe = safeToSpend(budget, spent, worth.spendable, input.today, input.month, expectedRecurring)
            if (safe != null) Hero.Daily(safe, pace, budget, spent, worth.spendable) else Hero.NeedsBudget(worth.spendable, spent)
        }
        running -> Hero.NeedsBudget(worth.spendable, spent)
        else -> {
            val flow = cashFlow(data.transactions.toStatRows())
            Hero.MonthSummary(spent, budget.takeIf { it > 0.0 }, flow.income, flow.net)
        }
    }

    // ---- savings ----------------------------------------------------------------------------
    val activePots = input.pots.filter { !it.archived }
    val potProgress = activePots.sortedBy { it.sortOrder }.map { pot ->
        val balance = input.potBalances[pot.id] ?: 0.0
        val target = pot.targetAmount?.takeIf { pot.kind == PotKind.GOAL && it > 0.0 }
        PotProgress(pot, balance, target, target?.let { (balance / it).toFloat().coerceIn(0f, 1f) })
    }
    val pending = if (running) {
        suggestions(
            activePots, input.potBalances, input.entries, input.month.toString(),
            availableToSave(worth.spendable, budget, spent)
        ).filter { it.remaining > 0.0 }
    } else emptyList()

    // ---- alerts -----------------------------------------------------------------------------
    val alerts = mutableListOf<Alert>()
    if (running) {
        val actualByCategory = data.transactions.filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.categoryId }.mapValues { (_, list) -> list.sumOf { it.amount }.round() }
        data.categories.filter { it.type == TransactionType.EXPENSE }.forEach { category ->
            val categoryBudget = data.getCategoryTotalBudget(category.id)
            val actual = actualByCategory[category.id] ?: 0.0
            if (categoryBudget > 0.0) {
                val ratio = actual / categoryBudget
                val percent = (ratio * 100).toInt()
                when {
                    actual > categoryBudget ->
                        alerts += Alert(AlertKind.OVER_BUDGET, category.name, actual, categoryBudget, percent, AlertAction.OpenBudgets)
                    ratio >= NEAR_BUDGET ->
                        alerts += Alert(AlertKind.NEAR_BUDGET, category.name, actual, categoryBudget, percent, AlertAction.OpenBudgets)
                }
            }
        }
        if (pace != null && !pace.onTrack) {
            alerts += Alert(AlertKind.PACE, "", pace.projectedMonthEnd, budget, null, AlertAction.OpenBudgets)
        }
        if (pending.isNotEmpty()) {
            alerts += Alert(AlertKind.SUGGESTIONS, "${pending.size}", pending.sumOf { it.remaining }.round(), null, null, AlertAction.ReserveSuggestions)
        }
    }
    activePots.filter { it.kind == PotKind.GOAL }.forEach { pot ->
        val balance = input.potBalances[pot.id] ?: 0.0
        val latest = input.entries.filter { it.potId == pot.id }.maxOfOrNull { it.timestamp }
        if (latest != null && isReached(pot, balance)) {
            val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(latest).atZone(input.zone).toLocalDate(), input.today)
            if (days in 0..GOAL_RECENT_DAYS) {
                alerts += Alert(AlertKind.GOAL_REACHED, pot.name, balance, pot.targetAmount, null, AlertAction.OpenSavings)
            }
        }
    }
    val walletNames = data.wallets.associate { it.id to it.name }
    input.gaps.groupBy { it.walletId }.forEach { (walletId, list) ->
        alerts += Alert(
            AlertKind.GAP, walletNames[walletId] ?: "A wallet", list.sumOf { it.amount }.round(), null, null,
            AlertAction.OpenWalletHistory(walletId)
        )
    }
    val ordered = alerts.sortedWith(
        compareBy<Alert> { it.kind.ordinal }.thenByDescending { it.percent ?: 0 }.thenByDescending { kotlin.math.abs(it.amount) }
    ).take(MAX_ALERTS)

    // ---- wallets ----------------------------------------------------------------------------
    val gapByWallet = input.gaps.groupBy { it.walletId }.mapValues { (_, list) -> list.sumOf { it.amount }.round() }
    val cards = data.wallets.map { wallet ->
        val created = YearMonth.from(Instant.ofEpochMilli(wallet.creationTimestamp).atZone(input.zone))
        WalletCard(
            wallet = wallet,
            balance = balances[wallet.id] ?: 0.0,
            reserved = if (wallet.isSavings) input.reservedByWallet[wallet.id] ?: 0.0 else null,
            historical = input.month < created,
            gapAmount = gapByWallet[wallet.id]
        )
    }

    return HomeReport(
        month = input.month,
        isRunningMonth = running,
        hero = hero,
        strip = strip,
        alerts = ordered,
        pots = potProgress,
        pendingSuggestions = pending,
        wallets = cards,
        recent = data.transactions.take(RECENT_COUNT),
        expenseBudget = budget,
        plannedSavings = input.plannedSavings,
        due = pendingRecurring.take(MAX_DUE),
        dueCount = pendingRecurring.size,
        categories = data.categories,
        subcategories = data.subcategories
    )
}
