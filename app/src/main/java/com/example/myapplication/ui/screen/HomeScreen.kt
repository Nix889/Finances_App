package com.example.myapplication.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.Category
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.SwapHoriz
import com.example.myapplication.ui.viewmodel.HomeViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.HeroCardCornerRadius
import com.example.myapplication.ui.components.IconCornerRadius
import com.example.myapplication.ui.components.MonthStepper
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.ui.components.StandardTransactionAmount
import com.example.myapplication.ui.components.transactionDisplayLabel
import com.example.myapplication.util.formatCurrencyOrMask

import androidx.compose.material.icons.filled.Menu
import androidx.compose.runtime.LaunchedEffect
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.ui.components.MonthlyBudgetConfirmationDialog
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.colorFromHex
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToWallets: () -> Unit,
    onNavigateToTransaction: () -> Unit,
    onNavigateToStatistics: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenWalletHistory: (walletId: String) -> Unit = {}
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    val showBudgetConfirmation by viewModel.showBudgetConfirmation.collectAsState()
    val plannedSavings by viewModel.plannedSavings.collectAsState()
    val balanceGaps by viewModel.balanceGaps.collectAsState()

    LaunchedEffect(monthlyData.monthYear) {
        viewModel.checkMonthlyBudgetConfirmation()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Finance Dashboard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Open Menu")
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToStatistics) {
                        Icon(Icons.Default.BarChart, contentDescription = "Statistics")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateToTransaction,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Transaction")
            }
        }
    ) { innerPadding ->
        if (showBudgetConfirmation) {
            MonthlyBudgetConfirmationDialog(
                currentMonthYear = monthlyData.monthYear,
                totalPreviousExpenseBudget = monthlyData.getTotalExpenseBudget(),
                totalPreviousSavingsTarget = plannedSavings,
                onConfirmAndCopy = { viewModel.confirmMonthlyBudget(copyFromPreviousMonth = true) },
                onCustomize = { viewModel.confirmMonthlyBudget(copyFromPreviousMonth = false); onNavigateToStatistics() },
                onDismiss = { viewModel.dismissBudgetConfirmation() }
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                MonthStepper(
                    monthYear = monthlyData.monthYear,
                    onMonthChange = { viewModel.changeMonth(it) },
                    onReturnToCurrent = {
                        viewModel.changeMonth(LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM")))
                    }
                )
            }

            item {
                TotalBalanceCard(monthlyData, plannedSavings)
            }

            if (balanceGaps.isNotEmpty()) {
                item {
                    UntrackedDifferenceCard(
                        gaps = balanceGaps,
                        walletNames = monthlyData.wallets.associate { it.id to it.name },
                        onClick = {
                            val ids = balanceGaps.map { it.walletId }.distinct()
                            if (ids.size == 1) onOpenWalletHistory(ids.single()) else onNavigateToWallets()
                        }
                    )
                }
            }

            item {
                SectionHeader(
                    title = "My Wallets",
                    action = {
                        TextButton(onClick = onNavigateToWallets) {
                            Text("Manage")
                        }
                    }
                )
            }

            item {
                WalletRow(monthlyData, monthlyData.monthYear)
            }

            item {
                SectionHeader(title = "Recent Transactions")
            }

            if (monthlyData.transactions.isEmpty()) {
                item {
                    EmptyState("No transactions yet")
                }
            } else {
                // The month query is ordered newest-first.
                items(monthlyData.transactions.take(10), key = { it.id }) { transaction ->
                    val wallet = monthlyData.wallets.find { it.id == transaction.walletId }
                    TransactionItem(
                        transaction = transaction,
                        categoryName = transactionDisplayLabel(transaction, monthlyData.categories, monthlyData.wallets, monthlyData.subcategories),
                        walletName = wallet?.name ?: "Unknown",
                        categories = monthlyData.categories
                    )
                }
            }
            
            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun TotalBalanceCard(monthlyData: MonthlyData, plannedSavings: Double) {
    val totalBalance = monthlyData.wallets.sumOf { monthlyData.getWalletBalance(it.id) }
    val isPrivacyMode = LocalPrivacyMode.current
    val globalBudget = monthlyData.getGlobalMonthlyBudget(plannedSavings)
    val expenseBudget = monthlyData.getTotalExpenseBudget()
    val savingsBudget = plannedSavings

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight(),
        shape = RoundedCornerShape(HeroCardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    "Total Balance",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                )
                Text(
                    formatCurrencyOrMask(totalBalance, isPrivacyMode),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }

            if (globalBudget > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Global Budget", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
                        Text(formatCurrencyOrMask(globalBudget, isPrivacyMode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Expenses / Savings", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
                        Text(
                            "${formatCurrencyOrMask(expenseBudget, isPrivacyMode)} / ${formatCurrencyOrMask(savingsBudget, isPrivacyMode)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WalletRow(monthlyData: MonthlyData, currentMonthYear: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (monthlyData.wallets.isEmpty()) {
            EmptyState("No wallets created", Modifier.weight(1f))
        } else {
            monthlyData.wallets.take(3).forEach { wallet ->
                WalletSmallCard(wallet, monthlyData.getWalletBalance(wallet.id), currentMonthYear, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun WalletSmallCard(wallet: Wallet, balance: Double, currentMonthYear: String, modifier: Modifier = Modifier) {
    val isPrivacyMode = LocalPrivacyMode.current

    val anchorMonthStr = Instant.ofEpochMilli(wallet.creationTimestamp)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy-MM"))

    val isLegacy = currentMonthYear < anchorMonthStr
    val walletColor = colorFromHex(wallet.colorHex)

    Card(
        modifier = modifier.height(100.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = walletColor.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.AccountBalanceWallet,
                    contentDescription = null,
                    tint = walletColor
                )
                if (isLegacy) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            "HIST",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Column {
                Text(
                    wallet.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
                Text(
                    formatCurrencyOrMask(balance, isPrivacyMode),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TransactionItem(transaction: Transaction, categoryName: String, walletName: String, categories: List<Category>) {
    val isPrivacyMode = LocalPrivacyMode.current

    val category = categories.find { it.id == transaction.categoryId }
    val icon = if (category != null) {
        CategoryIcons.getIconByName(category.iconName)
    } else {
        when(transaction.type) {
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
            if (isPrivacyMode) {
                Text("••••", fontWeight = FontWeight.Bold)
            } else {
                StandardTransactionAmount(transaction)
            }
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

/** Reminder that some wallet's recorded transactions do not add up to its balance checkpoints. */
@Composable
fun UntrackedDifferenceCard(
    gaps: List<com.example.myapplication.data.balance.BalanceGap>,
    walletNames: Map<String, String>,
    onClick: () -> Unit
) {
    val isPrivacyMode = LocalPrivacyMode.current
    val wallets = gaps.map { it.walletId }.distinct()
    val total = gaps.sumOf { it.amount }
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Untracked difference", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                if (wallets.size == 1) {
                    "${walletNames[wallets.single()] ?: "A wallet"}: ${formatCurrencyOrMask(total, isPrivacyMode)} not explained by your transactions."
                } else {
                    "${wallets.size} wallets have money your transactions do not explain."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text("Review in Balance history", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
