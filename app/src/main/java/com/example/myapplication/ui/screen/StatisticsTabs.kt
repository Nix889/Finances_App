package com.example.myapplication.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.example.myapplication.ui.components.charts.compactAmount
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.stats.BudgetInsight
import com.example.myapplication.data.stats.CategoryTrend
import com.example.myapplication.data.stats.Delta
import com.example.myapplication.data.stats.MonthCashFlow
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.StatisticsReport
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.ExpenseColor
import com.example.myapplication.ui.components.IncomeColor
import com.example.myapplication.ui.components.charts.LegendDot
import com.example.myapplication.ui.components.charts.MonthlyColumnChart
import com.example.myapplication.ui.components.charts.TrendLineChart
import com.example.myapplication.util.colorFromHex
import com.example.myapplication.util.formatCurrencyOrMask
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val TAB_PADDING = PaddingValues(16.dp)

// ---- shared bits -----------------------------------------------------------------------------

private fun monthLabels(months: List<YearMonth>): List<String> {
    val multiYear = months.map { it.year }.distinct().size > 1
    val format = DateTimeFormatter.ofPattern(if (multiYear) "MMM yy" else "MMM")
    return months.map { it.format(format) }
}

private fun percentText(value: Double): String = "${(value * 100).roundToInt()}%"

/** "+12% vs previous" / "-$30.00 vs previous". [higherIsBad]: for spending an increase is shown in the error colour. */
@Composable
private fun DeltaLabel(delta: Delta, higherIsBad: Boolean, modifier: Modifier = Modifier) {
    val privacy = LocalPrivacyMode.current
    if (abs(delta.change) < 0.005) {
        Text("No change vs previous", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
        return
    }
    val sign = if (delta.change > 0) "+" else "-"
    val text = delta.changePercent?.let { "$sign${abs(it).roundToInt()}% vs previous" }
        ?: "$sign${formatCurrencyOrMask(abs(delta.change), privacy)} vs previous"
    val good = (delta.change < 0) == higherIsBad
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = if (good) IncomeColor else ExpenseColor,
        modifier = modifier
    )
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    footer: @Composable () -> Unit = {}
) {
    Card(
        modifier = modifier.let { if (onClick != null) it.clickable { onClick() } else it },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = valueColor)
            footer()
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun chartSummary(prefix: String, labels: List<String>, values: List<Double?>, format: (Double) -> String): String {
    if (LocalPrivacyMode.current) return "$prefix. Values are hidden in privacy mode."
    return prefix + ". " + labels.zip(values).joinToString("; ") { (label, v) -> "$label ${v?.let(format) ?: "no data"}" }
}

// ---- Overview --------------------------------------------------------------------------------

@Composable
fun OverviewTab(
    report: StatisticsReport,
    walletNames: Map<String, String>,
    onOpenPeriodTransactions: (Period, PeriodFilter) -> Unit
) {
    val privacy = LocalPrivacyMode.current
    val o = report.overview
    fun money(v: Double) = formatCurrencyOrMask(v, privacy)
    val empty = o.cashFlow.income == 0.0 && o.cashFlow.expense == 0.0

    LazyColumn(contentPadding = TAB_PADDING, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    "Income", money(o.cashFlow.income), Modifier.weight(1f), IncomeColor,
                    onClick = { onOpenPeriodTransactions(report.period, PeriodFilter(type = "INCOME")) }
                ) { if (o.hasPrevious) DeltaLabel(o.comparison.income, higherIsBad = false) }
                StatCard(
                    "Expenses", money(o.cashFlow.expense), Modifier.weight(1f), ExpenseColor,
                    onClick = { onOpenPeriodTransactions(report.period, PeriodFilter(type = "EXPENSE")) }
                ) { if (o.hasPrevious) DeltaLabel(o.comparison.expense, higherIsBad = true) }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Net", money(o.cashFlow.net), Modifier.weight(1f)) {
                    if (o.hasPrevious) DeltaLabel(o.comparison.net, higherIsBad = false)
                }
                StatCard("Savings rate", o.cashFlow.savingsRate?.let(::percentText) ?: "n/a", Modifier.weight(1f)) {
                    Text(
                        if (o.cashFlow.savingsRate == null) "No income in this period" else "Share of income not spent",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (empty) {
            item { EmptyState("No income or expenses in this period.") }
        } else {
            item {
                SectionCard("Income vs expenses") {
                    val labels = monthLabels(o.monthly.map { it.month })
                    val desc = chartSummary(
                        "Income and expenses by month", labels, o.monthly.map { it.cashFlow.income - it.cashFlow.expense }
                    ) { "net ${formatCurrencyOrMask(it, false)}" }
                    MonthlyColumnChart(
                        labels = labels,
                        first = o.monthly.map { it.cashFlow.income },
                        second = o.monthly.map { it.cashFlow.expense },
                        firstColor = IncomeColor,
                        secondColor = ExpenseColor,
                        contentDescription = desc,
                        isPrivacyMode = privacy
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        LegendDot(IncomeColor, "Income")
                        LegendDot(ExpenseColor, "Expenses")
                    }
                }
            }
        }

        if (o.hasPrevious && o.movers.isNotEmpty()) {
            item {
                SectionCard("Biggest changes vs previous period") {
                    o.movers.forEach { mover ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                onOpenPeriodTransactions(report.period, PeriodFilter(categoryId = mover.categoryId))
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(colorFromHex(mover.colorHex)))
                                Text(mover.name)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(money(mover.delta.current), fontWeight = FontWeight.SemiBold)
                                DeltaLabel(mover.delta, higherIsBad = true)
                            }
                        }
                    }
                }
            }
        }

        if (o.cashFlow.adjustments != 0.0) {
            item {
                Text(
                    "Balance adjustments of ${money(o.cashFlow.adjustments)} are not counted as income or expenses.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (o.gaps.isNotEmpty()) {
            item {
                val names = o.gaps.map { walletNames[it.walletId] ?: "a wallet" }.distinct().joinToString()
                Text(
                    "Includes an untracked difference of ${money(o.gaps.sumOf { it.amount })} in $names; it is not counted as income or expense.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---- Spending --------------------------------------------------------------------------------

@Composable
fun SpendingTab(
    report: StatisticsReport,
    onOpenPeriodTransactions: (Period, PeriodFilter) -> Unit
) {
    val privacy = LocalPrivacyMode.current
    val s = report.spending
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    fun money(v: Double) = formatCurrencyOrMask(v, privacy)

    LazyColumn(contentPadding = TAB_PADDING, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            StatCard("Total spent", money(s.totalExpense), Modifier.fillMaxWidth(), ExpenseColor) {
                if (s.previousExpense > 0.0 || s.totalExpense > 0.0) DeltaLabel(Delta(s.totalExpense, s.previousExpense), higherIsBad = true)
            }
        }
        if (s.rows.isEmpty()) {
            item { EmptyState("No spending in this period.") }
        }
        items(s.rows, key = { it.categoryId }) { row ->
            val isExpanded = expanded[row.categoryId] == true
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenPeriodTransactions(report.period, PeriodFilter(categoryId = row.categoryId)) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(colorFromHex(row.colorHex)))
                        Text(row.name, fontWeight = FontWeight.Medium)
                        Text("${row.percent}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(money(row.total), fontWeight = FontWeight.SemiBold)
                    if (row.subcategories.size > 1 || row.subcategories.any { it.subCategoryId != null }) {
                        IconButton(onClick = { expanded[row.categoryId] = !isExpanded }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (isExpanded) "Hide subcategories of ${row.name}" else "Show subcategories of ${row.name}"
                            )
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = { row.share.toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = colorFromHex(row.colorHex),
                    trackColor = colorFromHex(row.colorHex).copy(alpha = 0.12f),
                    strokeCap = StrokeCap.Round
                )
                DeltaLabel(row.delta, higherIsBad = true)
                if (isExpanded) {
                    row.subcategories.forEach { sub ->
                        Row(
                            Modifier.fillMaxWidth().padding(start = 20.dp).clickable {
                                onOpenPeriodTransactions(
                                    report.period,
                                    if (sub.subCategoryId != null) PeriodFilter(categoryId = row.categoryId, subCategoryId = sub.subCategoryId)
                                    else PeriodFilter(categoryId = row.categoryId, withoutSubcategory = true)
                                )
                            },
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${sub.name} · ${percentText(sub.share)}", style = MaterialTheme.typography.bodySmall)
                            Text(money(sub.total), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (s.topConcepts.isNotEmpty()) {
            item {
                SectionCard("Where it went") {
                    s.topConcepts.forEach { concept ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${concept.concept} · ${concept.count}x", style = MaterialTheme.typography.bodyMedium)
                            Text(money(concept.total), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

// ---- Compare ---------------------------------------------------------------------------------

private val NAME_WIDTH = 132.dp
private val CELL_WIDTH = 64.dp
private val LINE_HEIGHT = 38.dp

/**
 * Spending per category and subcategory over the last months, side by side, so it is easy to see which ones go up
 * or down. The names stay in place while the months scroll sideways; the last column is the last month against the
 * one before it. Tap a category to fold it, a subcategory to see its transactions of the last month.
 */
@Composable
fun CompareTab(
    report: StatisticsReport,
    onOpenPeriodTransactions: (Period, PeriodFilter) -> Unit
) {
    val privacy = LocalPrivacyMode.current
    val compare = report.compare
    val anchor = compare.months.lastOrNull()
    val scroll = rememberScrollState()
    val folded = remember { mutableStateMapOf<String, Boolean>() }
    val labels = monthLabels(compare.months)

    fun amount(value: Double) = when {
        value == 0.0 -> "-"
        privacy -> "•••"
        else -> compactAmount(value)
    }

    LazyColumn(contentPadding = TAB_PADDING, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (anchor == null || compare.categories.isEmpty()) {
            item { EmptyState("No spending in the last ${compare.months.size.coerceAtLeast(1)} months.") }
            return@LazyColumn
        }
        item {
            Text(
                "Spending per subcategory in the last ${compare.months.size} months, up to ${anchor.format(DateTimeFormatter.ofPattern("MMMM yyyy"))}. " +
                    "Tap a subcategory to see its transactions of that month.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(NAME_WIDTH))
                Row(Modifier.weight(1f).horizontalScroll(scroll)) {
                    labels.forEach { CompareCell(it, bold = true) }
                    CompareCell("vs prev.", bold = true)
                }
            }
        }
        compare.categories.forEach { category ->
            val isFolded = folded[category.categoryId] == true
            item(key = category.categoryId) {
                CompareLine(
                    scroll = scroll,
                    name = category.name,
                    dotColor = colorFromHex(category.colorHex),
                    folded = isFolded,
                    values = category.values.map(::amount),
                    change = category.change,
                    bold = true,
                    onClick = { folded[category.categoryId] = !isFolded }
                )
            }
            if (!isFolded) {
                items(category.subcategories, key = { "${category.categoryId}/${it.subCategoryId}" }) { sub ->
                    CompareLine(
                        scroll = scroll,
                        name = sub.name,
                        values = sub.values.map(::amount),
                        change = sub.change,
                        bold = false,
                        onClick = {
                            onOpenPeriodTransactions(
                                Period.Month(anchor),
                                if (sub.subCategoryId != null) PeriodFilter(categoryId = category.categoryId, subCategoryId = sub.subCategoryId)
                                else PeriodFilter(categoryId = category.categoryId, withoutSubcategory = true)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CompareLine(
    scroll: ScrollState,
    name: String,
    values: List<String>,
    change: Delta,
    bold: Boolean,
    onClick: () -> Unit,
    dotColor: Color? = null,
    folded: Boolean? = null
) {
    Row(
        Modifier.fillMaxWidth().height(LINE_HEIGHT).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.width(NAME_WIDTH).padding(start = if (bold) 0.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dotColor != null) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                name,
                style = if (bold) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (folded != null) {
                Icon(
                    if (folded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                    contentDescription = if (folded) "Show subcategories of $name" else "Hide subcategories of $name",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Row(Modifier.weight(1f).horizontalScroll(scroll)) {
            values.forEachIndexed { index, text -> CompareCell(text, bold = bold || index == values.lastIndex) }
            ChangeCell(change)
        }
    }
}

@Composable
private fun CompareCell(text: String, bold: Boolean = false) {
    Text(
        text,
        modifier = Modifier.width(CELL_WIDTH),
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1
    )
}

/** The last month against the one before: spending up is shown in the error colour, down in the good one. */
@Composable
private fun ChangeCell(change: Delta) {
    val (text, color) = when {
        change.current == 0.0 && change.previous == 0.0 -> "" to MaterialTheme.colorScheme.onSurfaceVariant
        change.previous == 0.0 -> "new" to ExpenseColor
        abs(change.change) < 0.005 -> "=" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> {
            val percent = ((change.changePercent ?: 0.0)).roundToInt()
            (if (change.change > 0) "+$percent%" else "$percent%") to if (change.change > 0) ExpenseColor else IncomeColor
        }
    }
    Text(
        text,
        modifier = Modifier.width(CELL_WIDTH),
        textAlign = TextAlign.End,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
        maxLines = 1
    )
}

// ---- Budgets ---------------------------------------------------------------------------------

/** What the budget means for saving: money left unspent, or overspent, next to what was really saved. */
@Composable
private fun BudgetInsightCard(insight: BudgetInsight) {
    val privacy = LocalPrivacyMode.current
    fun money(v: Double) = formatCurrencyOrMask(v, false)
    // The real saving depends on income and pots, which Privacy Mode hides.
    fun hidden(v: Double) = formatCurrencyOrMask(v, privacy)
    val under = insight.difference >= 0.0
    val percent = (insight.differenceShare * 100).roundToInt()
    SectionCard("What this means") {
        val headline = when {
            under && insight.ongoing -> "So far you have spent ${money(insight.difference)} less than budgeted (${percent}% under)."
            under -> "You spent ${money(insight.difference)} less than budgeted (${percent}% under): that is money you did not need to spend."
            insight.ongoing -> "So far you have spent ${money(-insight.difference)} more than budgeted (${percent}% over)."
            else -> "You spent ${money(-insight.difference)} more than budgeted (${percent}% over)."
        }
        Text(headline, color = if (under) IncomeColor else ExpenseColor, fontWeight = FontWeight.SemiBold)
        Text(
            if (insight.netSaved >= 0.0) "Income minus expenses: ${hidden(insight.netSaved)} saved."
            else "You spent ${hidden(-insight.netSaved)} more than you earned.",
            style = MaterialTheme.typography.bodyMedium
        )
        if (insight.reservedInPots != 0.0) {
            Text("Reserved in saving pots: ${hidden(insight.reservedInPots)}.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun BudgetsTab(
    report: StatisticsReport,
    onOpenPeriodTransactions: (Period, PeriodFilter) -> Unit,
    onNavigateToCategories: () -> Unit
) {
    // Budgets, and what was spent against them, stay visible in Privacy Mode.
    val b = report.budgets
    fun money(v: Double) = formatCurrencyOrMask(v, false)

    LazyColumn(contentPadding = TAB_PADDING, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!b.hasAnyBudget) {
            item {
                SectionCard("No budgets for this period") {
                    Text("Set a budget for each subcategory in Categories to see how spending compares.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onNavigateToCategories) { Text("Set budgets") }
                }
            }
        } else {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onNavigateToCategories) { Text("Edit budgets") }
                }
            }
            b.insight?.let { insight ->
                item { BudgetInsightCard(insight) }
            }
            item {
                SectionCard("Budget vs spent") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Spent ${money(b.totalActual)}")
                        Text("of ${money(b.totalBudget)}")
                    }
                    val over = b.totalActual > b.totalBudget
                    LinearProgressIndicator(
                        progress = { (b.totalActual / b.totalBudget).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp),
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                    Text(
                        if (over) "Over budget by ${money(b.totalActual - b.totalBudget)}" else "${money(b.totalBudget - b.totalActual)} left",
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            b.pace?.let { pace ->
                item {
                    SectionCard("This month's pace") {
                        Text("Day ${pace.daysElapsed} of ${pace.daysInMonth}: an even pace would be at ${money(pace.expectedSpentByNow)}.")
                        Text(
                            if (pace.onTrack) "At this rate you will spend ${money(pace.projectedMonthEnd)}: within budget."
                            else "At this rate you will spend ${money(pace.projectedMonthEnd)}: over budget.",
                            color = if (pace.onTrack) IncomeColor else ExpenseColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        items(b.rows, key = { it.categoryId }) { row ->
            Column(
                Modifier.fillMaxWidth().clickable { onNavigateToCategories() },
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(colorFromHex(row.colorHex)))
                        Text(row.name, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        if (row.hasBudget) "${money(row.actual)} / ${money(row.budget)}" else "${money(row.actual)} / no budget",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (row.hasBudget) {
                    val color = if (row.isOver) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    LinearProgressIndicator(
                        progress = { (row.actual / row.budget).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = color,
                        trackColor = color.copy(alpha = 0.12f),
                        strokeCap = StrokeCap.Round
                    )
                    if (row.isOver) {
                        Text("Over by ${money(row.actual - row.budget)}", color = color, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item {
            Text(
                "A category's budget is the sum of its subcategories' budgets, set in Categories.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---- Trends ----------------------------------------------------------------------------------

@Composable
fun TrendsTab(
    report: StatisticsReport,
    expenseCategories: List<Category>,
    selectedCategory: String?,
    onSelectCategory: (String?) -> Unit
) {
    val privacy = LocalPrivacyMode.current
    val t = report.trends
    val labels = monthLabels(t.months)
    fun money(v: Double) = formatCurrencyOrMask(v, privacy)

    LazyColumn(contentPadding = TAB_PADDING, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (t.months.size < 2) {
            item { EmptyState("Choose 3M, 6M, 12M, YTD or Year to see how things change over time.") }
            return@LazyColumn
        }
        item {
            SectionCard("Net per month") {
                TrendLineChart(
                    labels = labels, values = t.net, color = MaterialTheme.colorScheme.primary,
                    valueLabel = { com.example.myapplication.ui.components.charts.compactAmount(it) },
                    contentDescription = chartSummary("Net per month", labels, t.net) { formatCurrencyOrMask(it, false) },
                    isPrivacyMode = privacy
                )
            }
        }
        item {
            SectionCard("Savings rate") {
                TrendLineChart(
                    labels = labels, values = t.savingsRate.map { it?.times(100) }, color = IncomeColor,
                    valueLabel = { "${it.roundToInt()}%" },
                    contentDescription = chartSummary("Savings rate per month", labels, t.savingsRate.map { it?.times(100) }) { "${it.roundToInt()}%" },
                    isPrivacyMode = false
                )
            }
        }
        item {
            SectionCard("Total balance at the start of each month") {
                TrendLineChart(
                    labels = labels, values = t.totalBalance, color = MaterialTheme.colorScheme.tertiary,
                    valueLabel = { com.example.myapplication.ui.components.charts.compactAmount(it) },
                    contentDescription = chartSummary("Total balance", labels, t.totalBalance) { formatCurrencyOrMask(it, false) },
                    isPrivacyMode = privacy
                )
                Text(
                    "All wallets together; loans are not included.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            SectionCard("A category over time") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(expenseCategories, key = { it.id }) { category ->
                        FilterChip(
                            selected = category.id == selectedCategory,
                            onClick = { onSelectCategory(if (category.id == selectedCategory) null else category.id) },
                            label = { Text(category.name) }
                        )
                    }
                }
                val trend: CategoryTrend? = t.category
                if (trend == null) {
                    Text("Pick a category to see its monthly spending.", style = MaterialTheme.typography.bodySmall)
                } else {
                    MonthlyColumnChart(
                        labels = labels,
                        first = trend.values,
                        second = null,
                        firstColor = colorFromHex(trend.colorHex),
                        secondColor = Color.Transparent,
                        contentDescription = chartSummary("${trend.name} per month", labels, trend.values) { formatCurrencyOrMask(it, false) },
                        isPrivacyMode = privacy
                    )
                    Text(
                        "Average ${money(trend.values.average())} a month",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
