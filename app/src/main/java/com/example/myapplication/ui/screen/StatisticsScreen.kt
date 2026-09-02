package com.example.myapplication.ui.screen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.ExpenseColor
import com.example.myapplication.ui.components.IncomeColor
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.formatCurrencyOrMask
import java.time.format.DateTimeFormatter
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    viewModel: FinanceViewModel,
    onNavigateBack: () -> Unit,
    onOpenDrawer: () -> Unit = {}
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    val currentMonthYear by viewModel.currentMonthYear.collectAsState()
    var showBudgetDialog by remember { mutableStateOf<Category?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    
    // Range State
    var startMonth by remember { mutableStateOf(currentMonthYear) }
    var endMonth by remember { mutableStateOf(currentMonthYear) }
    var isRangeMode by remember { mutableStateOf(false) }

    val transactionsForRange by if (isRangeMode) {
        viewModel.getTransactionsForRange(startMonth, endMonth).collectAsState(initial = emptyList())
    } else {
        remember(monthlyData.transactions) { mutableStateOf(monthlyData.transactions) }
    }

    val expenseTransactions = transactionsForRange.filter { it.type == TransactionType.EXPENSE }
    val totalExpense = expenseTransactions.sumOf { it.amount }
    
    val currentTotalBalance = monthlyData.wallets.sumOf { monthlyData.getWalletBalance(it.id) }
    
    // Derived total initial balance for the current view
    val initialTotalBalance = monthlyData.wallets.sumOf { wallet ->
        monthlyData.walletConfigs.find { it.walletId == wallet.id }?.initialBalance ?: 0.0
    }

    val categoryTotals = expenseTransactions.groupBy { it.categoryId }
        .mapValues { it.value.sumOf { t -> t.amount } }
        .toList()
        .sortedByDescending { it.second }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Financial Insights", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isRangeMode) "Comparison Range" else "Single Month",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Switch(
                            checked = isRangeMode,
                            onCheckedChange = { isRangeMode = it }
                        )
                    }

                    if (isRangeMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                MonthSelector(
                                    currentMonthYear = startMonth,
                                    onMonthChange = { startMonth = it },
                                    label = "From"
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                MonthSelector(
                                    currentMonthYear = endMonth,
                                    onMonthChange = { endMonth = it },
                                    label = "To"
                                )
                            }
                        }
                    } else {
                        MonthSelector(
                            currentMonthYear = currentMonthYear,
                            onMonthChange = { viewModel.changeMonth(it) }
                        )
                    }
                }
            }

            if (isRangeMode && transactionsForRange.isNotEmpty()) {
                item {
                    SectionHeader(title = "Monthly Trends")
                }
                item {
                    MonthlyTrendChart(transactions = transactionsForRange)
                }
            }

            // Balance Comparison Card
            item {
                BalanceComparisonCard(
                    initial = initialTotalBalance,
                    current = currentTotalBalance
                )
            }

            if (expenseTransactions.isEmpty() && monthlyData.categories.none { it.type == TransactionType.EXPENSE }) {
                item {
                    EmptyState("No expense data or categories for this month")
                }
            } else {
                item {
                    SectionHeader(title = "Budget vs Actual")
                }

                // Show all expense categories and their budgets
                val expenseCategories = monthlyData.categories.filter { it.type == TransactionType.EXPENSE }
                items(expenseCategories) { category ->
                    val actual = categoryTotals.find { it.first == category.id }?.second ?: 0.0
                    val budget = monthlyData.categoryBudgets[category.id] ?: 0.0
                    
                    BudgetComparisonItem(
                        category = category,
                        actual = actual,
                        budget = budget,
                        onClick = { showBudgetDialog = category }
                    )
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    SectionHeader(title = "Expense Distribution")
                }

                item {
                    DonutChart(
                        categoryTotals = categoryTotals,
                        categories = monthlyData.categories,
                        total = totalExpense
                    )
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { showImportDialog = true }) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Advanced: Import raw JSON data")
                }
            }
        }

        if (showImportDialog) {
            AlertDialog(
                onDismissRequest = { showImportDialog = false },
                title = { Text("Import JSON Data") },
                text = {
                    Column {
                        Text("Paste your monthly data JSON here:")
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it },
                            modifier = Modifier.fillMaxWidth().height(200.dp),
                            textStyle = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.importDataFromJson(importText)
                        showImportDialog = false
                        importText = ""
                    }) {
                        Text("Import")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showImportDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (showBudgetDialog != null) {
            val category = showBudgetDialog!!
            var input by remember { mutableStateOf(monthlyData.categoryBudgets[category.id]?.toString() ?: "0") }
            AlertDialog(
                onDismissRequest = { showBudgetDialog = null },
                title = { Text("Set Budget: ${category.name}") },
                text = {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("Monthly Budget") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        viewModel.updateCategoryBudget(category.id, input.toDoubleOrNull() ?: 0.0)
                        showBudgetDialog = null
                    }) {
                        Text("Save")
                    }
                }
            )
        }
    }
}

@Composable
fun BudgetComparisonItem(category: Category, actual: Double, budget: Double, onClick: () -> Unit) {
    val isPrivacyMode = LocalPrivacyMode.current
    val progress = if (budget > 0) (actual / budget).toFloat().coerceIn(0f, 1.2f) else 0f
    val isOverBudget = budget > 0 && actual > budget
    val color = if (isOverBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val catColor = try { Color(android.graphics.Color.parseColor(category.colorHex)) } catch (e: Exception) { Color.Gray }

    Column(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(Modifier.size(12.dp), shape = RoundedCornerShape(6.dp), color = catColor) {}
                Spacer(Modifier.width(8.dp))
                Text(category.name, fontWeight = FontWeight.Medium)
            }
            if (isPrivacyMode) {
                Text("•••• / ••••", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("${formatCurrency(actual)} / ${formatCurrency(budget)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        
        LinearProgressIndicator(
            progress = { progress.coerceAtMost(1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            color = color,
            trackColor = color.copy(alpha = 0.1f),
            strokeCap = StrokeCap.Round
        )
        
        if (isOverBudget) {
            val overAmount = if (isPrivacyMode) "••••" else formatCurrency(actual - budget)
            Text("Over budget by $overAmount", color = color, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun MonthSelector(currentMonthYear: String, onMonthChange: (String) -> Unit, label: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { 
                    val date = LocalDate.parse("$currentMonthYear-01")
                    onMonthChange(date.minusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM")))
                }) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Month")
                }
                Text(
                    text = currentMonthYear,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                IconButton(onClick = { 
                    val date = LocalDate.parse("$currentMonthYear-01")
                    onMonthChange(date.plusMonths(1).format(DateTimeFormatter.ofPattern("yyyy-MM")))
                }) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next Month")
                }
            }
        }
    }
}

@Composable
fun MonthlyTrendChart(transactions: List<Transaction>) {
    val monthlyTotals = transactions.groupBy { 
        val date = java.time.Instant.ofEpochMilli(it.dateTimestamp)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
        date.format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy"))
    }.mapValues { (_, trans) ->
        val income = trans.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
        val expense = trans.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount }
        income to expense
    }.toList().sortedBy { 
        java.time.YearMonth.parse(it.first, java.time.format.DateTimeFormatter.ofPattern("MMM yyyy")).atDay(1)
    }

    if (monthlyTotals.isEmpty()) return

    val maxVal = monthlyTotals.maxOf { maxOf(it.second.first, it.second.second) }.coerceAtLeast(1.0)
    
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            monthlyTotals.forEach { (month, totals) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(month, style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().height(24.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Income bar
                        val incomeWeight = (totals.first / maxVal).toFloat().coerceIn(0.01f, 1f)
                        Box(
                            modifier = Modifier
                                .weight(incomeWeight)
                                .fillMaxHeight()
                                .background(IncomeColor, RoundedCornerShape(4.dp))
                        )
                        // Expense bar
                        val expenseWeight = (totals.second / maxVal).toFloat().coerceIn(0.01f, 1f)
                        Box(
                            modifier = Modifier
                                .weight(expenseWeight)
                                .fillMaxHeight()
                                .background(ExpenseColor, RoundedCornerShape(4.dp))
                        )
                        // Spacer to fill the rest of the row
                        val remaining = 2f - incomeWeight - expenseWeight
                        if (remaining > 0) {
                            Spacer(Modifier.weight(remaining))
                        }
                    }
                }
            }
            
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(IncomeColor, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text("Income", style = MaterialTheme.typography.labelSmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(ExpenseColor, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(4.dp))
                    Text("Expense", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DonutChart(categoryTotals: List<Pair<String, Double>>, categories: List<Category>, total: Double) {
    val isPrivacyMode = LocalPrivacyMode.current
    Box(modifier = Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        val animateProgress by animateFloatAsState(targetValue = 1f, animationSpec = tween(durationMillis = 1000))
        
        Canvas(modifier = Modifier.size(200.dp)) {
            var startAngle = -90f
            categoryTotals.forEach { (catId, amount) ->
                val category = categories.find { it.id == catId }
                val sweepAngle = if (total > 0) (amount / total).toFloat() * 360f * animateProgress else 0f
                val color = try { Color(android.graphics.Color.parseColor(category?.colorHex ?: "#CCCCCC")) } catch (e: Exception) { Color.Gray }
                
                drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = sweepAngle,
                    useCenter = false,
                    style = Stroke(width = 40f, cap = StrokeCap.Round),
                    size = Size(size.width, size.height)
                )
                startAngle += sweepAngle
            }
        }
        
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Total Exp", style = MaterialTheme.typography.labelMedium)
            Text(formatCurrencyOrMask(total, isPrivacyMode), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
    }

    // Progress Bar style distribution chart
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var currentWeight = 0f
            categoryTotals.forEach { (catId, amount) ->
                val category = categories.find { it.id == catId }
                val weight = if (total > 0) (amount / total).toFloat() else 0f
                val color = try { Color(android.graphics.Color.parseColor(category?.colorHex ?: "#CCCCCC")) } catch (e: Exception) { Color.Gray }
                
                if (weight > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(if (1f - currentWeight > 0) weight / (1f - currentWeight) else 0f)
                            .background(color)
                    )
                    currentWeight += weight
                }
            }
        }
        
        // Legend
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categoryTotals.forEach { (catId, amount) ->
                val category = categories.find { it.id == catId }
                val percentage = if (total > 0) (amount / total * 100).toInt() else 0
                val color = try { Color(android.graphics.Color.parseColor(category?.colorHex ?: "#CCCCCC")) } catch (e: Exception) { Color.Gray }
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(12.dp).background(color, RoundedCornerShape(2.dp)))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        "${category?.name ?: "Unknown"}: $percentage%",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
fun BalanceComparisonCard(initial: Double, current: Double) {
    val isPrivacyMode = LocalPrivacyMode.current
    val diff = current - initial
    val color = if (diff >= 0) IncomeColor else ExpenseColor
    val percentage = if (initial != 0.0) (diff / initial) * 100 else 0.0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Balance Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Starting", style = MaterialTheme.typography.labelMedium)
                    Text(formatCurrencyOrMask(initial, isPrivacyMode), style = MaterialTheme.typography.titleMedium)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Current", style = MaterialTheme.typography.labelMedium)
                    Text(formatCurrencyOrMask(current, isPrivacyMode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (diff >= 0) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val profitText = if (isPrivacyMode) "•••• (•••%)" else "${formatCurrency(diff)} (${String.format(java.util.Locale.US, "%.1f", percentage)}%)"
                Text(
                    text = "${if (diff >= 0) "Profit" else "Loss"}: $profitText",
                    color = color,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

