package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedVisibility
import com.example.myapplication.data.model.MonthlyData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.util.formatCurrencyOrMask
import java.time.LocalDate
import java.time.YearMonth
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.ui.viewmodel.TransactionsViewModel
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.MonthStepper
import com.example.myapplication.ui.components.ExpenseColor
import com.example.myapplication.ui.components.IncomeColor
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.ui.components.StandardTransactionAmount
import com.example.myapplication.ui.components.transactionDisplayLabel
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.formatCurrency
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TransactionListScreen(
    viewModel: TransactionsViewModel,
    onOpenDrawer: () -> Unit,
    onNavigateToTransactionEntry: () -> Unit,
    onNavigateToEditTransaction: (String) -> Unit,
    onNavigateToDuplicateTransaction: (String) -> Unit,
    onMakeRecurring: (String) -> Unit = {}
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val monthYear by viewModel.currentMonthYear.collectAsStateWithLifecycle()
    val isPrivacyMode = LocalPrivacyMode.current

    var searchQuery by remember { mutableStateOf("") }
    var filters by remember { mutableStateOf(TransactionFilters()) }
    var showFilters by remember { mutableStateOf(false) }
    var showChart by remember { mutableStateOf(false) }
    var menuForId by remember { mutableStateOf<String?>(null) }

    // Searchable text per transaction is built once per data change, off the main thread, and the
    // query is debounced, so typing only does cheap `contains` checks.
    val searchIndex by produceState(emptyMap<String, String>(), monthlyData) {
        value = withContext(Dispatchers.Default) { buildSearchIndex(monthlyData) }
    }
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedQuery = ""
        } else {
            delay(150)
            debouncedQuery = searchQuery.trim().lowercase()
        }
    }

    val filteredTransactions = remember(monthlyData, searchIndex, debouncedQuery, filters) {
        monthlyData.transactions
            .filter { transaction ->
                filters.matches(transaction) &&
                    (debouncedQuery.isEmpty() || searchIndex[transaction.id]?.contains(debouncedQuery) == true)
            }
            .sortedByDescending { it.dateTimestamp }
    }

    val zone = ZoneId.systemDefault()
    val grouped = remember(filteredTransactions) {
        filteredTransactions.groupBy { Instant.ofEpochMilli(it.dateTimestamp).atZone(zone).toLocalDate() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Transactions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNavigateToTransactionEntry) {
                Icon(Icons.Default.Add, contentDescription = "Add Transaction")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // Month selector
            MonthStepper(
                monthYear = monthYear,
                onMonthChange = { viewModel.changeMonth(it) },
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            // Search + filters button
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search transactions...") },
                    modifier = Modifier.weight(1f),
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        { IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Clear, contentDescription = "Clear search") } }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                BadgedBox(badge = {
                    if (filters.activeCount > 0) Badge { Text(filters.activeCount.toString()) }
                }) {
                    FilledTonalIconButton(onClick = { showFilters = true }) {
                        Icon(Icons.Default.FilterList, contentDescription = "Filters")
                    }
                }
            }

            // Collapsible daily chart (starts collapsed to leave room for the list)
            TextButton(
                onClick = { showChart = !showChart },
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Text(if (showChart) "Hide daily activity" else "Show daily activity")
                Icon(if (showChart) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(visible = showChart) {
                DailyActivityChart(monthlyData.transactions)
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredTransactions.isEmpty()) {
                    item {
                        EmptyState(
                            if (monthlyData.transactions.isEmpty()) "No transactions yet this month." else "No transactions match your filters."
                        )
                    }
                }
                grouped.forEach { (day, dayTransactions) ->
                    stickyHeader(key = "day-$day") {
                        DayHeader(day, dayTransactions, isPrivacyMode)
                    }
                    items(dayTransactions, key = { it.id }) { transaction ->
                        val wallet = monthlyData.wallets.find { it.id == transaction.walletId }
                        Box {
                            TransactionCard(
                                transaction = transaction,
                                categoryName = transactionDisplayLabel(transaction, monthlyData.categories, monthlyData.wallets, monthlyData.subcategories),
                                walletName = wallet?.name ?: "Unknown",
                                categories = monthlyData.categories,
                                onClick = { onNavigateToEditTransaction(transaction.id) },
                                onLongClick = { menuForId = transaction.id }
                            )
                            // Only the long-pressed row hosts a menu (not one per row).
                            if (menuForId == transaction.id) DropdownMenu(
                                expanded = true,
                                onDismissRequest = { menuForId = null }
                            ) {
                                if (transaction.type != TransactionType.ADJUSTMENT) {
                                    DropdownMenuItem(
                                        text = { Text("Duplicate") },
                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            menuForId = null
                                            onNavigateToDuplicateTransaction(transaction.id)
                                        }
                                    )
                                }
                                if (transaction.type in listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)) {
                                    DropdownMenuItem(
                                        text = { Text("Make recurring") },
                                        leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null) },
                                        onClick = {
                                            menuForId = null
                                            onMakeRecurring(transaction.id)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuForId = null
                                        viewModel.deleteTransaction(transaction.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        TransactionFilterSheet(
            filters = filters,
            monthlyData = monthlyData,
            onFiltersChange = { filters = it },
            onDismiss = { showFilters = false }
        )
    }
}

/**
 * What the transactions did to the money held: income, borrowed money and balance adjustments add, expenses and
 * lent money subtract, and transfers between your own wallets do nothing.
 */
internal fun dayNet(transactions: List<Transaction>): Double = transactions.sumOf {
    when (it.type) {
        TransactionType.INCOME, TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT -> it.amount
        TransactionType.EXPENSE, TransactionType.LOAN_GIVEN -> -it.amount
        TransactionType.TRANSFER -> 0.0
    }
}

/** Sticky "Today / Yesterday / Mon, Sep 12" header with that day's net total (transfers excluded). */
@Composable
internal fun DayHeader(day: LocalDate, transactions: List<Transaction>, isPrivacyMode: Boolean) {
    val today = LocalDate.now()
    val label = when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DAY_HEADER_FORMAT)
    }
    val net = dayNet(transactions)
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                formatCurrencyOrMask(net, isPrivacyMode),
                style = MaterialTheme.typography.labelLarge,
                color = if (net >= 0) IncomeColor else ExpenseColor
            )
        }
    }
}

@Composable
fun DailyActivityChart(transactions: List<Transaction>) {
    val dailyData = transactions
        .groupBy {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(it.dateTimestamp), ZoneId.systemDefault()).dayOfMonth
        }.mapValues { dayNet(it.value) }

    val maxVal = (dailyData.values.map { Math.abs(it) }.maxOrNull() ?: 1.0).coerceAtLeast(1.0)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("Daily Net Activity", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxSize()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val canvasWidth = size.width
                    val canvasHeight = size.height
                    val barWidth = canvasWidth / 31f // Max 31 days
                    
                    dailyData.forEach { (day, amount) ->
                        val barHeight = (Math.abs(amount) / maxVal * (canvasHeight / 2)).toFloat()
                        val x = (day - 1) * barWidth
                        val y = if (amount >= 0) (canvasHeight / 2) - barHeight else (canvasHeight / 2)
                        
                        drawRect(
                            color = if (amount >= 0) IncomeColor else ExpenseColor,
                            topLeft = Offset(x + 2f, y),
                            size = Size(barWidth - 4f, barHeight.coerceAtLeast(2f))
                        )
                    }
                    
                    // Center Line
                    drawLine(
                        color = Color.Gray.copy(alpha = 0.5f),
                        start = Offset(0f, canvasHeight / 2),
                        end = Offset(canvasWidth, canvasHeight / 2),
                        strokeWidth = 1f
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionCard(
    transaction: Transaction,
    categoryName: String,
    walletName: String,
    categories: List<Category>,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(transaction.dateTimestamp), ZoneId.systemDefault())
    val formatter = CARD_DATE_FORMAT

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

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    transaction.concept.ifEmpty { categoryName },
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge
                )
                val subtext = buildString {
                    append(categoryName)
                    append(" • ")
                    append(walletName)
                    append(" • ")
                    append(date.format(formatter))
                    if (transaction.note.isNotBlank()) {
                        append(" • ")
                        append(transaction.note)
                    }
                }
                Text(subtext, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StandardTransactionAmount(transaction)
        }
    }
}

private val CARD_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM dd, HH:mm")
private val DAY_HEADER_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")

/** transaction id -> lowercase text that search matches against (note, concept, label, wallet, subcategory, amount). */
private fun buildSearchIndex(data: MonthlyData): Map<String, String> {
    val walletNames = data.wallets.associate { it.id to it.name }
    val subcategoryNames = data.subcategories.associate { it.id to it.name }
    return data.transactions.associate { tx ->
        val label = transactionDisplayLabel(tx, data.categories, data.wallets, data.subcategories)
        tx.id to listOf(
            tx.note, tx.concept, label,
            walletNames[tx.walletId].orEmpty(), subcategoryNames[tx.subCategoryId].orEmpty(),
            formatCurrency(tx.amount)
        ).joinToString(" ").lowercase()
    }
}
