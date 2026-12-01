package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.home.Alert
import com.example.myapplication.data.home.AlertAction
import com.example.myapplication.data.home.AlertKind
import com.example.myapplication.data.recurring.DueOccurrence
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListScope
import com.example.myapplication.ui.components.isWide
import com.example.myapplication.ui.components.rememberWindowWidth
import com.example.myapplication.data.home.Hero
import com.example.myapplication.data.home.HomeReport
import com.example.myapplication.data.home.PotProgress
import com.example.myapplication.data.home.WalletCard
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.domain.QuickPick
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.HeroCardCornerRadius
import com.example.myapplication.ui.components.IconCornerRadius
import com.example.myapplication.ui.components.MonthStepper
import com.example.myapplication.ui.components.BudgetRolloverDialog
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.ui.components.StandardTransactionAmount
import com.example.myapplication.ui.components.transactionDisplayLabel
import com.example.myapplication.ui.viewmodel.HomeUiState
import com.example.myapplication.ui.viewmodel.HomeViewModel
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.colorFromHex
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.formatCurrencyOrMask
import kotlin.math.abs

/**
 * The dashboard. Everything shown comes from one [HomeReport]: a hero (safe to spend today, or the
 * best available fallback), the spendable / reserved / net-worth strip, up to three alerts, quick add,
 * the savings pots, every wallet and the latest transactions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToWallets: () -> Unit,
    onNavigateToTransaction: () -> Unit,
    onNavigateToStatistics: () -> Unit,
    onOpenBudgets: () -> Unit = onNavigateToStatistics,
    onOpenDrawer: () -> Unit,
    onOpenWalletHistory: (walletId: String) -> Unit = {},
    onQuickAdd: (type: String) -> Unit = {},
    onQuickPick: (QuickPick) -> Unit = {},
    onOpenSavings: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onOpenTransactions: () -> Unit = {},
    onOpenRecurring: () -> Unit = {},
    /** Something to tell the user about backups, shown until it is solved. */
    backupWarning: String? = null,
    onOpenSettings: () -> Unit = {}
) {
    var adjusting by remember { mutableStateOf<DueOccurrence?>(null) }
    adjusting?.let { occurrence ->
        AdjustDueDialog(
            occurrence = occurrence,
            onConfirm = { amount, date -> viewModel.addDue(occurrence, amount, date); adjusting = null },
            onDismiss = { adjusting = null }
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val rolloverOffer by viewModel.rolloverOffer.collectAsStateWithLifecycle()
    val monthYear by viewModel.currentMonthYear.collectAsStateWithLifecycle()
    val quickPicks by viewModel.quickPicks.collectAsStateWithLifecycle()

    LaunchedEffect(monthYear) {
        viewModel.checkMonthlyBudgetConfirmation()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Dashboard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Open Menu") }
                },
                actions = {
                    IconButton(onClick = onNavigateToStatistics) { Icon(Icons.Default.BarChart, contentDescription = "Statistics") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateToTransaction,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) { Icon(Icons.Default.Add, contentDescription = "Add Transaction") }
        }
    ) { innerPadding ->
        when (val s = state) {
            HomeUiState.Loading -> Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is HomeUiState.Ready -> {
                val report = s.report
                rolloverOffer?.let { offer ->
                    BudgetRolloverDialog(
                        month = report.month.toString(),
                        offer = offer,
                        categories = report.categories,
                        subcategories = report.subcategories,
                        onApply = viewModel::applyRollover,
                        onSkip = viewModel::dismissRollover
                    )
                }
                val top: LazyListScope.() -> Unit = {
                    item {
                        MonthStepper(
                            monthYear = report.month.toString(),
                            onMonthChange = viewModel::changeMonth,
                            onReturnToCurrent = viewModel::backToThisMonth
                        )
                    }
                    item { HeroCard(report.hero, onNavigateToWallets, onOpenCategories) }
                    if (backupWarning != null && report.wallets.isNotEmpty()) {
                        item { BackupWarningCard(backupWarning, onOpenSettings) }
                    }
                    if (report.wallets.isNotEmpty()) item { StripRow(report) }
                    if (report.due.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "Due",
                                action = {
                                    if (report.dueCount > report.due.size) {
                                        TextButton(onClick = onOpenRecurring) { Text("Review all ${report.dueCount}") }
                                    }
                                }
                            )
                        }
                        items(report.due, key = { it.key }) { occurrence ->
                            DueItemCard(
                                occurrence = occurrence,
                                walletName = report.wallets.firstOrNull { it.wallet.id == occurrence.rule.walletId }?.wallet?.name.orEmpty(),
                                showMonth = occurrence.month != report.month,
                                onAdd = { viewModel.addDue(occurrence) },
                                onAdjust = { adjusting = occurrence },
                                onSkip = { viewModel.skipDue(occurrence) }
                            )
                        }
                    }
                    items(report.alerts) { alert ->
                        AlertCard(alert) {
                            when (val action = alert.action) {
                                AlertAction.OpenBudgets -> onOpenBudgets()
                                AlertAction.OpenSavings -> onOpenSavings()
                                AlertAction.ReserveSuggestions -> viewModel.reserveSuggested()
                                is AlertAction.OpenWalletHistory -> onOpenWalletHistory(action.walletId)
                            }
                        }
                    }
                    if (report.wallets.isNotEmpty()) item { QuickAddRow(onQuickAdd) }
                    if (report.wallets.isNotEmpty() && quickPicks.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Frequent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                QuickPickRow(
                                    picks = quickPicks,
                                    categories = report.categories,
                                    subcategories = report.subcategories,
                                    wallets = report.wallets.map { it.wallet }.filter { !it.archived },
                                    onPick = onQuickPick,
                                    onTogglePin = viewModel::togglePin
                                )
                                Text(
                                    "Tap to record one, hold to pin it.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                val bottom: LazyListScope.() -> Unit = {
                    if (report.pots.isNotEmpty()) {
                        item { SavingsStrip(report, onOpenSavings, viewModel::reserveSuggested) }
                    }
                    if (report.wallets.isNotEmpty()) {
                        item {
                            SectionHeader(
                                title = "My Wallets",
                                action = { TextButton(onClick = onNavigateToWallets) { Text("Manage") } }
                            )
                        }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(report.wallets.filter { !it.wallet.archived }, key = { it.wallet.id }) { card ->
                                    WalletCarouselCard(card, onClick = onNavigateToWallets, onOpenHistory = { onOpenWalletHistory(card.wallet.id) })
                                }
                            }
                        }
                    }
                    item { SectionHeader(title = "Recent Transactions") }
                    if (report.recent.isEmpty()) {
                        item { EmptyState("No transactions yet") }
                    } else {
                        // The month query is ordered newest-first.
                        items(report.recent, key = { it.id }) { transaction ->
                            TransactionRow(transaction, report)
                        }
                        item {
                            TextButton(onClick = onOpenTransactions, modifier = Modifier.fillMaxWidth()) { Text("See all transactions") }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(80.dp)) }
                }
                val columnModifier = Modifier.fillMaxHeight()
                val gap = Arrangement.spacedBy(16.dp)
                if (rememberWindowWidth().isWide) {
                    Row(Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        LazyColumn(columnModifier.weight(1f), verticalArrangement = gap, content = top)
                        LazyColumn(columnModifier.weight(1f), verticalArrangement = gap, content = bottom)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(innerPadding),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        verticalArrangement = gap
                    ) {
                        top()
                        bottom()
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupWarningCard(message: String, onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSettings),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp)
        )
    }
}

// ---- hero ------------------------------------------------------------------------------------

@Composable
private fun HeroCard(hero: Hero, onNavigateToWallets: () -> Unit, onOpenCategories: () -> Unit) {
    val privacy = LocalPrivacyMode.current
    // What the money in the wallets or earned is stays hidden in Privacy Mode; budgets and spending stay visible.
    fun money(v: Double) = formatCurrencyOrMask(v, privacy)
    fun budgetMoney(v: Double) = formatCurrency(v)
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HeroCardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (hero) {
                Hero.Empty -> {
                    Text("Welcome", style = MaterialTheme.typography.labelLarge, color = onPrimary.copy(alpha = 0.7f))
                    Text("Add a wallet to start tracking", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = onPrimary)
                    FilledTonalButton(onClick = onNavigateToWallets) { Text("Open Wallets") }
                }
                is Hero.Daily -> {
                    Text("Safe to spend today", style = MaterialTheme.typography.labelLarge, color = onPrimary.copy(alpha = 0.7f))
                    Text(
                        budgetMoney(hero.value.perDay),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = onPrimary
                    )
                    Text(
                        when {
                            hero.value.overspent -> "This month's budget is used up."
                            else -> "${budgetMoney(hero.value.remaining)} left of ${budgetMoney(hero.budget)} · ${hero.value.daysLeft} days to go"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = onPrimary
                    )
                    if (hero.value.limitedByBalance && !hero.value.overspent) {
                        Text("Limited by the money you have in your wallets.", style = MaterialTheme.typography.labelMedium, color = onPrimary.copy(alpha = 0.8f))
                    }
                    PaceBar(hero)
                }
                is Hero.NeedsBudget -> {
                    Text("Spendable now", style = MaterialTheme.typography.labelLarge, color = onPrimary.copy(alpha = 0.7f))
                    Text(money(hero.spendable), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.ExtraBold, color = onPrimary)
                    Text("Set a budget to see what is safe to spend each day.", style = MaterialTheme.typography.bodyMedium, color = onPrimary)
                    FilledTonalButton(onClick = onOpenCategories) { Text("Set a budget") }
                }
                is Hero.MonthSummary -> {
                    Text("Month summary", style = MaterialTheme.typography.labelLarge, color = onPrimary.copy(alpha = 0.7f))
                    Text("Spent ${budgetMoney(hero.spent)}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = onPrimary)
                    Text(
                        listOfNotNull(
                            hero.budget?.let { "Budget ${budgetMoney(it)}" },
                            "Income ${money(hero.income)}",
                            "Net ${money(hero.net)}"
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = onPrimary
                    )
                }
            }
        }
    }
}

/** Spent so far against the budget, with a tick where an even pace would be today. */
@Composable
private fun PaceBar(hero: Hero.Daily) {
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val spentFraction = (hero.spent / hero.budget).toFloat().coerceIn(0f, 1f)
    val paceFraction = hero.pace?.let { (it.expectedSpentByNow / hero.budget).toFloat().coerceIn(0f, 1f) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(10.dp)) {
            LinearProgressIndicator(
                progress = { spentFraction },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = if (hero.pace?.onTrack == false || hero.value.overspent) MaterialTheme.colorScheme.errorContainer else onPrimary,
                trackColor = onPrimary.copy(alpha = 0.25f),
                strokeCap = StrokeCap.Round
            )
            if (paceFraction != null) {
                Box(Modifier.fillMaxWidth(paceFraction).height(10.dp), contentAlignment = Alignment.CenterEnd) {
                    Box(Modifier.width(2.dp).height(10.dp).background(onPrimary))
                }
            }
        }
        hero.pace?.let { pace ->
            Text(
                if (pace.onTrack) "On pace for the month" else "Ahead of an even pace",
                style = MaterialTheme.typography.labelMedium,
                color = onPrimary.copy(alpha = 0.85f)
            )
        }
    }
}

// ---- strip, alerts, quick add ----------------------------------------------------------------

@Composable
private fun StripRow(report: HomeReport) {
    val privacy = LocalPrivacyMode.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StripTile("Spendable", formatCurrencyOrMask(report.strip.spendable, privacy), Modifier.weight(1f))
        StripTile("Reserved", formatCurrencyOrMask(report.strip.reserved, privacy), Modifier.weight(1f))
        StripTile("Net worth", formatCurrencyOrMask(report.strip.netWorth.total, privacy), Modifier.weight(1f))
    }
}

@Composable
private fun StripTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun AlertCard(alert: Alert, onClick: () -> Unit) {
    val privacy = LocalPrivacyMode.current
    fun money(v: Double) = formatCurrencyOrMask(v, privacy)
    // Budget alerts only talk about spending against a budget, which Privacy Mode leaves visible.
    fun budgetMoney(v: Double) = formatCurrency(v)
    val (title, detail) = when (alert.kind) {
        AlertKind.OVER_BUDGET -> "${alert.subject} is over budget" to "Spent ${budgetMoney(alert.amount)} of ${budgetMoney(alert.limit ?: 0.0)}"
        AlertKind.NEAR_BUDGET -> "${alert.subject} is at ${alert.percent}% of its budget" to "Spent ${budgetMoney(alert.amount)} of ${budgetMoney(alert.limit ?: 0.0)}"
        AlertKind.PACE -> "Spending is ahead of pace" to "At this rate you will spend ${budgetMoney(alert.amount)} against a budget of ${budgetMoney(alert.limit ?: 0.0)}"
        AlertKind.SUGGESTIONS -> "Savings waiting" to "Reserve ${money(alert.amount)} across ${alert.subject} pot(s)"
        AlertKind.GOAL_REACHED -> "${alert.subject} reached its goal" to "${money(alert.amount)} saved"
        AlertKind.GAP -> "Untracked difference in ${alert.subject}" to "${money(alert.amount)} is not explained by your transactions"
    }
    val container = when (alert.kind) {
        AlertKind.OVER_BUDGET, AlertKind.PACE, AlertKind.GAP -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        AlertKind.GOAL_REACHED -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            if (alert.kind == AlertKind.SUGGESTIONS) {
                Spacer(Modifier.width(8.dp))
                Button(onClick = onClick) { Text("Reserve") }
            }
        }
    }
}

@Composable
private fun QuickAddRow(onQuickAdd: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { onQuickAdd("EXPENSE") }, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Filled.TrendingDown, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Expense")
        }
        FilledTonalButton(onClick = { onQuickAdd("INCOME") }, modifier = Modifier.weight(1f)) {
            Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Income")
        }
        FilledTonalButton(onClick = { onQuickAdd("TRANSFER") }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Transfer")
        }
    }
}

// ---- savings and wallets ---------------------------------------------------------------------

@Composable
private fun SavingsStrip(report: HomeReport, onOpenSavings: () -> Unit, onReserve: () -> Unit) {
    val privacy = LocalPrivacyMode.current
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onOpenSavings() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Savings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            report.pots.take(3).forEach { PotRow(it, privacy) }
            if (report.pots.size > 3) {
                Text("+${report.pots.size - 3} more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (report.pendingSuggestions.isNotEmpty()) {
                Button(onClick = onReserve) { Text("Reserve ${formatCurrencyOrMask(report.pendingTotal, privacy)}") }
            }
        }
    }
}

@Composable
private fun PotRow(progress: PotProgress, privacy: Boolean) {
    val color = colorFromHex(progress.pot.colorHex, MaterialTheme.colorScheme.primary)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(progress.pot.name, fontWeight = FontWeight.Medium)
            Text(
                if (progress.target != null) "${formatCurrencyOrMask(progress.balance, privacy)} / ${formatCurrencyOrMask(progress.target, privacy)}"
                else formatCurrencyOrMask(progress.balance, privacy),
                style = MaterialTheme.typography.bodySmall
            )
        }
        progress.fraction?.let { fraction ->
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = color,
                trackColor = color.copy(alpha = 0.15f),
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun WalletCarouselCard(card: WalletCard, onClick: () -> Unit, onOpenHistory: () -> Unit) {
    val privacy = LocalPrivacyMode.current
    val color = colorFromHex(card.wallet.colorHex, MaterialTheme.colorScheme.primary)
    Card(
        modifier = Modifier.width(168.dp).clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(card.wallet.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.weight(1f))
                if (card.historical) Badge("HIST")
            }
            Text(formatCurrencyOrMask(card.balance, privacy), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            card.reserved?.let {
                Text("${formatCurrencyOrMask(it, privacy)} reserved", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            card.gapAmount?.let {
                Row(
                    Modifier.clickable { onOpenHistory() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.History, contentDescription = "Balance history", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                    Text("Untracked ${if (it > 0) "+" else "-"}${formatCurrencyOrMask(abs(it), privacy)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(4.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            fontWeight = FontWeight.Bold
        )
    }
}

// ---- recent transactions ---------------------------------------------------------------------

@Composable
private fun TransactionRow(transaction: Transaction, report: HomeReport) {
    val wallet = report.wallets.firstOrNull { it.wallet.id == transaction.walletId }
    TransactionItem(
        transaction = transaction,
        categoryName = transactionDisplayLabel(transaction, report.categories, report.wallets.map { it.wallet }, report.subcategories),
        walletName = wallet?.wallet?.name ?: "Unknown",
        categories = report.categories
    )
}

@Composable
fun TransactionItem(transaction: Transaction, categoryName: String, walletName: String, categories: List<Category>) {
    val category = categories.find { it.id == transaction.categoryId }
    val icon = if (category != null) {
        CategoryIcons.getIconByName(category.iconName)
    } else {
        when (transaction.type) {
            TransactionType.INCOME -> Icons.AutoMirrored.Filled.TrendingUp
            TransactionType.EXPENSE -> Icons.AutoMirrored.Filled.TrendingDown
            TransactionType.TRANSFER -> Icons.Default.SwapHoriz
            else -> Icons.Default.History
        }
    }

    ListItem(
        headlineContent = {
            Text(transaction.concept.ifEmpty { categoryName }, fontWeight = FontWeight.SemiBold)
        },
        supportingContent = {
            val subtext = buildString {
                append(categoryName)
                append(" • ")
                append(walletName)
                if (transaction.note.isNotBlank()) {
                    append(" • ")
                    append(transaction.note)
                }
            }
            Text(subtext)
        },
        trailingContent = {
            StandardTransactionAmount(transaction)
        },
        leadingContent = {
            Surface(
                shape = RoundedCornerShape(IconCornerRadius),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null)
                }
            }
        }
    )
}
