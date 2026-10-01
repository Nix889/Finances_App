package com.example.myapplication.ui.screen

import androidx.compose.foundation.Canvas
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
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionListScreen(
    viewModel: FinanceViewModel,
    onOpenDrawer: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    var editingTransaction by remember { mutableStateOf<Transaction?>(null) }
    
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedSubCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedWalletId by remember { mutableStateOf<String?>(null) }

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
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // Filter Bar
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search transactions...") },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        { IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Clear, contentDescription = null) } }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                
                // Category Filter Chips
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategoryId == null,
                            onClick = {
                                selectedCategoryId = null
                                selectedSubCategoryId = null
                            },
                            label = { Text("All Categories") }
                        )
                    }
                    items(monthlyData.categories) { category ->
                        FilterChip(
                            selected = selectedCategoryId == category.id,
                            onClick = {
                                selectedCategoryId = category.id
                                selectedSubCategoryId = null
                            },
                            label = { Text(category.name) }
                        )
                    }
                }

                // Subcategory Filter Chips (when a Category is selected)
                if (selectedCategoryId != null) {
                    val availableSubcategories = monthlyData.subcategories.filter { it.categoryId == selectedCategoryId }
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = selectedSubCategoryId == null,
                                onClick = { selectedSubCategoryId = null },
                                label = { Text("All Subcategories") }
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedSubCategoryId == "",
                                onClick = { selectedSubCategoryId = "" },
                                label = { Text("General") }
                            )
                        }
                        items(availableSubcategories) { sub ->
                            FilterChip(
                                selected = selectedSubCategoryId == sub.id,
                                onClick = { selectedSubCategoryId = sub.id },
                                label = { Text(sub.name) }
                            )
                        }
                    }
                }
            }

            // Transaction Chart (Daily Activity)
            DailyActivityChart(monthlyData.transactions)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SectionHeader(title = "History")
                }

                val filteredTransactions = monthlyData.transactions
                    .filter { transaction ->
                        val label = transactionDisplayLabel(transaction, monthlyData.categories, monthlyData.wallets, monthlyData.subcategories)
                        val walletName = monthlyData.wallets.find { it.id == transaction.walletId }?.name.orEmpty()
                        val subcategoryName = monthlyData.subcategories.find { it.id == transaction.subCategoryId }?.name.orEmpty()
                        val amountText = formatCurrency(transaction.amount)
                        val query = searchQuery.trim()
                        val matchesSearch = query.isEmpty() ||
                            transaction.note.contains(query, ignoreCase = true) ||
                            transaction.concept.contains(query, ignoreCase = true) ||
                            label.contains(query, ignoreCase = true) ||
                            walletName.contains(query, ignoreCase = true) ||
                            subcategoryName.contains(query, ignoreCase = true) ||
                            amountText.contains(query, ignoreCase = true)
                        
                        val matchesCategory = selectedCategoryId == null || transaction.categoryId == selectedCategoryId
                        val matchesSubCategory = selectedSubCategoryId == null || (if (selectedSubCategoryId == "") transaction.subCategoryId.isNullOrEmpty() else transaction.subCategoryId == selectedSubCategoryId)
                        val matchesWallet = selectedWalletId == null || transaction.walletId == selectedWalletId
                        
                        matchesSearch && matchesCategory && matchesSubCategory && matchesWallet
                    }
                    .sortedByDescending { it.dateTimestamp }

                if (filteredTransactions.isEmpty()) {
                    item {
                        EmptyState(
                            if (monthlyData.transactions.isEmpty()) "No transactions yet this month." else "No transactions match your filters."
                        )
                    }
                }
                items(filteredTransactions) { transaction ->
                    val wallet = monthlyData.wallets.find { it.id == transaction.walletId }

                    TransactionCard(
                        transaction = transaction,
                        categoryName = transactionDisplayLabel(transaction, monthlyData.categories, monthlyData.wallets, monthlyData.subcategories),
                        walletName = wallet?.name ?: "Unknown",
                        categories = monthlyData.categories,
                        onClick = { editingTransaction = transaction }
                    )
                }
            }
        }
    }

    if (editingTransaction != null) {
        TransactionEditDialog(
            transaction = editingTransaction!!,
            categories = monthlyData.categories,
            subcategories = monthlyData.subcategories,
            wallets = monthlyData.wallets,
            onDismiss = { editingTransaction = null },
            onConfirm = { updated ->
                viewModel.updateTransaction(updated)
                editingTransaction = null
            },
            onDelete = {
                viewModel.deleteTransaction(editingTransaction!!.id)
                editingTransaction = null
            }
        )
    }
}

@Composable
fun DailyActivityChart(transactions: List<Transaction>) {
    val dailyData = transactions
        .filter { it.type != TransactionType.TRANSFER } // Transfers don't change total net wealth
        .groupBy {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(it.dateTimestamp), ZoneId.systemDefault()).dayOfMonth
        }.mapValues { it.value.sumOf { t -> if (t.type == TransactionType.INCOME || t.type == TransactionType.LOAN_TAKEN) t.amount else -t.amount } }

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

@Composable
fun TransactionCard(
    transaction: Transaction,
    categoryName: String,
    walletName: String,
    categories: List<Category>,
    onClick: () -> Unit
) {
    val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(transaction.dateTimestamp), ZoneId.systemDefault())
    val formatter = DateTimeFormatter.ofPattern("MMM dd, HH:mm")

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
            .clickable { onClick() },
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditDialog(
    transaction: Transaction,
    categories: List<Category>,
    subcategories: List<Subcategory>,
    wallets: List<Wallet>,
    onDismiss: () -> Unit,
    onConfirm: (Transaction) -> Unit,
    onDelete: () -> Unit
) {
    var amount by remember { mutableStateOf(transaction.amount.toString()) }
    var concept by remember { 
        mutableStateOf(
            transaction.concept.ifEmpty {
                transactionDisplayLabel(transaction, categories, wallets, subcategories)
            }
        ) 
    }
    var note by remember { mutableStateOf(transaction.note) }
    var selectedWalletId by remember { mutableStateOf(transaction.walletId) }
    var selectedCategoryId by remember { mutableStateOf(transaction.categoryId) }
    var selectedSubCategoryId by remember { mutableStateOf(transaction.subCategoryId) }
    var dateTimestamp by remember { mutableStateOf(transaction.dateTimestamp) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    
    val requiresCategory = transaction.type == TransactionType.EXPENSE || transaction.type == TransactionType.INCOME
    val isTransfer = transaction.type == TransactionType.TRANSFER

    fun getPresetConceptName(): String {
        return when (transaction.type) {
            TransactionType.TRANSFER -> "Transfer"
            TransactionType.LOAN_GIVEN -> "Loan given"
            TransactionType.LOAN_TAKEN -> "Loan received"
            else -> {
                val subcategory = subcategories.find { it.id == selectedSubCategoryId }
                if (subcategory != null) {
                    subcategory.name
                } else {
                    categories.find { it.id == selectedCategoryId }?.name ?: ""
                }
            }
        }
    }

    LaunchedEffect(selectedCategoryId) {
        if (concept.isBlank()) {
            concept = getPresetConceptName()
        }
    }

    LaunchedEffect(selectedSubCategoryId) {
        if (concept.isBlank()) {
            concept = getPresetConceptName()
        }
    }
    
    val amountValue = amount.toDoubleOrNull()
    val isValid = amountValue != null && amountValue > 0.0 && selectedWalletId.isNotBlank() &&
        (!requiresCategory || selectedCategoryId.isNotBlank())

    val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(dateTimestamp), ZoneId.systemDefault())
    val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = dateTimestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val selectedDateUtc = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        val updatedDateTime = date.withYear(selectedDateUtc.year)
                            .withMonth(selectedDateUtc.monthValue)
                            .withDayOfMonth(selectedDateUtc.dayOfMonth)
                        
                        dateTimestamp = updatedDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Transaction") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { input ->
                            val sanitized = input.replace(',', '.')
                            if (sanitized.isEmpty() || sanitized.all { char -> char.isDigit() || char == '.' }) {
                                if (sanitized.count { it == '.' } <= 1) {
                                    amount = sanitized
                                }
                            }
                        },
                        label = { Text("Amount") },
                        prefix = { Text("$") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = concept,
                        onValueChange = { concept = it },
                        label = { Text("Concept") },
                        trailingIcon = {
                            IconButton(onClick = { concept = getPresetConceptName() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reset Concept")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                item {
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Date & Time", style = MaterialTheme.typography.labelLarge)
                            Text(date.format(dateFormatter), style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(onClick = { showDatePicker = true }) {
                            Icon(Icons.Default.CalendarToday, contentDescription = "Select Date")
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(-24, -1, 1, 24).forEach { hours ->
                            val label = if (hours > 0) "+${hours}h" else "${hours}h"
                            SuggestionChip(
                                onClick = { dateTimestamp += hours * 3600000L },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                item {
                    Text("Wallet", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        wallets.filter { !isTransfer || it.id != transaction.categoryId }.forEach { wallet ->
                            FilterChip(
                                selected = selectedWalletId == wallet.id,
                                onClick = { selectedWalletId = wallet.id },
                                label = { Text(wallet.name) }
                            )
                        }
                    }
                }
                if (requiresCategory) {
                    item {
                        Text("Category", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            categories.filter { it.type == transaction.type }.forEach { category ->
                                FilterChip(
                                    selected = selectedCategoryId == category.id,
                                    onClick = { 
                                        selectedCategoryId = category.id 
                                        selectedSubCategoryId = null
                                    },
                                    label = { Text(category.name) }
                                )
                            }
                        }
                    }

                    val availableSubcategories = subcategories.filter { it.categoryId == selectedCategoryId }
                    if (availableSubcategories.isNotEmpty()) {
                        item {
                            Text("Subcategory (Optional)", style = MaterialTheme.typography.labelLarge)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                FilterChip(
                                    selected = selectedSubCategoryId == null,
                                    onClick = { selectedSubCategoryId = null },
                                    label = { Text("None / General") }
                                )
                                availableSubcategories.forEach { sub ->
                                    FilterChip(
                                        selected = selectedSubCategoryId == sub.id,
                                        onClick = { selectedSubCategoryId = sub.id },
                                        label = { Text(sub.name) }
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Button(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete Transaction")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(transaction.copy(
                        amount = amountValue ?: transaction.amount,
                        concept = concept,
                        note = note,
                        walletId = selectedWalletId,
                        categoryId = selectedCategoryId,
                        subCategoryId = if (requiresCategory) selectedSubCategoryId else null,
                        dateTimestamp = dateTimestamp
                    ))
                },
                enabled = isValid && concept.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showDeleteConfirm) {
        ConfirmDeleteDialog(
            title = "Delete transaction?",
            message = "This permanently deletes this transaction. This cannot be undone.",
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false }
        )
    }
}
