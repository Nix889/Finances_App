package com.example.myapplication.data.stats

import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.round
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Everything [buildStatisticsReport] needs; plain data so the whole report can be unit tested. */
data class StatisticsInput(
    val period: Period,
    val rows: List<StatRow>,
    val previousRows: List<StatRow>,
    val topConcepts: List<ConceptTotal>,
    val categories: List<Category>,
    val subcategories: List<Subcategory>,
    val categoryBudgets: List<CategoryBudget>,
    val subcategoryBudgets: List<SubcategoryBudget>,
    val timeline: BalanceTimeline,
    val walletIds: List<String>,
    val today: LocalDate,
    /** The category whose monthly spending the Trends tab charts, null for none. */
    val trendCategoryId: String? = null,
    /** Money put into saving pots during the period, net of what was taken out. */
    val reservedInPots: Double = 0.0,
    /** The months the Compare tab shows, oldest first, and the aggregate rows that cover them. */
    val compareMonths: List<YearMonth> = emptyList(),
    val compareRows: List<StatRow> = emptyList()
)

/** Immutable result for the four Statistics tabs. */
data class StatisticsReport(
    val period: Period,
    val overview: OverviewReport,
    val spending: SpendingReport,
    val budgets: BudgetsReport,
    val trends: TrendsReport,
    val compare: SubcategoryComparison = SubcategoryComparison(emptyList(), emptyList())
)

data class OverviewReport(
    val cashFlow: CashFlow,
    val previousCashFlow: CashFlow,
    /** False when the previous period has no income or expenses, so comparisons would be empty. */
    val hasPrevious: Boolean,
    val comparison: PeriodComparison,
    val monthly: List<MonthCashFlow>,
    val movers: List<CategoryMover>,
    /** Untracked differences between balance checkpoints that start inside the period. */
    val gaps: List<BalanceGap>
)

data class CategoryMover(val categoryId: String, val name: String, val colorHex: String, val delta: Delta)

data class SpendingReport(
    val totalExpense: Double,
    val previousExpense: Double,
    val rows: List<SpendingRow>,
    val topConcepts: List<ConceptTotal>
)

data class SpendingRow(
    val categoryId: String,
    val name: String,
    val colorHex: String,
    val total: Double,
    /** Fraction of all spending, 0..1. */
    val share: Double,
    /** Whole percent; the percents of all rows add up to exactly 100. */
    val percent: Int,
    val delta: Delta,
    val subcategories: List<SubcategoryRow>
)

data class SubcategoryRow(val subCategoryId: String?, val name: String, val total: Double, val share: Double)

data class BudgetsReport(
    val rows: List<BudgetRow>,
    val totalBudget: Double,
    val totalActual: Double,
    /** Month-end pace, only while the period is the month that is running now. */
    val pace: MonthPace?,
    val hasAnyBudget: Boolean,
    /** What the budget says about saving or overspending in the period; null without a budget. */
    val insight: BudgetInsight? = null
)

/**
 * The budget against what really happened. [difference] is what was left of the budget (negative: overspent);
 * [netSaved] is the real saving, income minus expenses; [reservedInPots] is what went into saving pots.
 * [ongoing] is true while the period includes the month that is still running.
 */
data class BudgetInsight(
    val budget: Double,
    val spent: Double,
    val income: Double,
    val reservedInPots: Double,
    val ongoing: Boolean
) {
    val difference: Double get() = (budget - spent).round()
    val netSaved: Double get() = (income - spent).round()

    /** How far from the budget the spending is, as a fraction of the budget (0.1 = 10%). */
    val differenceShare: Double get() = if (budget > 0.0) kotlin.math.abs(difference) / budget else 0.0
}

data class BudgetRow(val categoryId: String, val name: String, val colorHex: String, val budget: Double, val actual: Double) {
    val hasBudget: Boolean get() = budget > 0.0
    val isOver: Boolean get() = hasBudget && actual > budget
    val remaining: Double get() = (budget - actual).round()
}

data class TrendsReport(
    val months: List<YearMonth>,
    val expense: List<Double>,
    val income: List<Double>,
    val net: List<Double>,
    val savingsRate: List<Double?>,
    /** Sum of every wallet's balance at the start of each month (loans excluded); null when unknown. */
    val totalBalance: List<Double?>,
    val category: CategoryTrend?
)

data class CategoryTrend(val categoryId: String, val name: String, val colorHex: String, val values: List<Double>)

private const val UNCATEGORIZED = "Uncategorized"
private const val UNCATEGORIZED_COLOR = "#9E9E9E"

fun buildStatisticsReport(input: StatisticsInput): StatisticsReport {
    val months = input.period.months()
    val byId = input.categories.associateBy { it.id }
    fun nameOf(id: String) = byId[id]?.name ?: UNCATEGORIZED
    fun colorOf(id: String) = byId[id]?.colorHex ?: UNCATEGORIZED_COLOR

    val cashFlow = cashFlow(input.rows)
    val previousCashFlow = cashFlow(input.previousRows)
    val breakdown = categoryBreakdown(input.rows)
    val previousBreakdown = categoryBreakdown(input.previousRows)

    // ---- Overview ---------------------------------------------------------------------------
    val movers = categoryDeltas(breakdown, previousBreakdown)
        .filter { abs(it.delta.change) >= 0.005 }
        .take(3)
        .map { CategoryMover(it.categoryId, nameOf(it.categoryId), colorOf(it.categoryId), it.delta) }
    val monthSet = months.toSet()
    val overview = OverviewReport(
        cashFlow = cashFlow,
        previousCashFlow = previousCashFlow,
        hasPrevious = previousCashFlow.income != 0.0 || previousCashFlow.expense != 0.0,
        comparison = periodComparison(cashFlow, previousCashFlow),
        monthly = monthlyCashFlow(input.rows, months),
        movers = movers,
        gaps = input.timeline.gaps().filter { it.to in monthSet }
    )

    // ---- Spending ---------------------------------------------------------------------------
    val percents = roundedPercentages(breakdown.map { it.share })
    val previousTotals = previousBreakdown.associate { it.categoryId to it.total }
    val subRows = subcategoryBreakdown(input.rows).groupBy { it.categoryId }
    val subNames = input.subcategories.associate { it.id to it.name }
    val spendingRows = breakdown.mapIndexed { index, item ->
        val categoryTotal = item.total
        SpendingRow(
            categoryId = item.categoryId,
            name = nameOf(item.categoryId),
            colorHex = colorOf(item.categoryId),
            total = categoryTotal,
            share = item.share,
            percent = percents[index],
            delta = Delta(categoryTotal, previousTotals[item.categoryId] ?: 0.0),
            subcategories = subRows[item.categoryId].orEmpty().map { sub ->
                SubcategoryRow(
                    subCategoryId = sub.subCategoryId,
                    name = sub.subCategoryId?.let { subNames[it] } ?: "General",
                    total = sub.total,
                    share = if (categoryTotal > 0.0) sub.total / categoryTotal else 0.0
                )
            }
        )
    }
    val spending = SpendingReport(
        totalExpense = cashFlow.expense,
        previousExpense = previousCashFlow.expense,
        rows = spendingRows,
        topConcepts = input.topConcepts
    )

    // ---- Budgets ----------------------------------------------------------------------------
    val budgets = budgetForPeriod(months, input.categories, input.subcategories, input.categoryBudgets, input.subcategoryBudgets)
    val actuals = breakdown.associate { it.categoryId to it.total }
    val expenseCategoryIds = input.categories.filter { it.type == TransactionType.EXPENSE }.map { it.id }
    val budgetRows = (expenseCategoryIds.map { id ->
        BudgetRow(id, nameOf(id), colorOf(id), budgets[id] ?: 0.0, actuals[id] ?: 0.0)
    } + actuals.filterKeys { it !in expenseCategoryIds }.map { (id, actual) ->
        // Spending on a category that no longer exists still counts towards the total.
        BudgetRow(id, nameOf(id), colorOf(id), 0.0, actual)
    }).filter { it.hasBudget || it.actual > 0.0 }
        .sortedWith(compareByDescending<BudgetRow> { it.actual }.thenBy { it.name })
    val totalBudget = budgetRows.sumOf { it.budget }.round()
    val period = input.period
    val runningMonth = (period as? Period.Month)?.month?.takeIf { it == YearMonth.from(input.today) }
    val budgetsReport = BudgetsReport(
        rows = budgetRows,
        totalBudget = totalBudget,
        totalActual = cashFlow.expense,
        pace = runningMonth?.let { monthPace(totalBudget, cashFlow.expense, input.today, it) },
        hasAnyBudget = totalBudget > 0.0,
        insight = if (totalBudget > 0.0) {
            BudgetInsight(
                budget = totalBudget,
                spent = cashFlow.expense,
                income = cashFlow.income,
                reservedInPots = input.reservedInPots.round(),
                ongoing = YearMonth.from(input.today) in monthSet
            )
        } else null
    )

    // ---- Trends -----------------------------------------------------------------------------
    val monthly = overview.monthly
    val balances = months.map { month ->
        input.walletIds.mapNotNull { input.timeline.opening(it, month) }.takeIf { it.isNotEmpty() }?.sum()?.round()
    }
    val trendCategory = input.trendCategoryId?.let { id ->
        val perMonth = input.rows
            .filter { it.type == TransactionType.EXPENSE && it.categoryId == id }
            .groupBy { it.monthYear }
        CategoryTrend(id, nameOf(id), colorOf(id), months.map { m -> perMonth[m.toString()].orEmpty().sumOf { it.total }.round() })
    }
    val trends = TrendsReport(
        months = months,
        expense = monthly.map { it.cashFlow.expense },
        income = monthly.map { it.cashFlow.income },
        net = monthly.map { it.cashFlow.net },
        savingsRate = monthly.map { it.cashFlow.savingsRate },
        totalBalance = balances,
        category = trendCategory
    )

    val compare = buildSubcategoryComparison(input.compareMonths, input.compareRows, input.categories, input.subcategories)

    return StatisticsReport(input.period, overview, spending, budgetsReport, trends, compare)
}
