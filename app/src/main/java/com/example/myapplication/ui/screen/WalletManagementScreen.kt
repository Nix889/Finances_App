package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.util.colorFromHex
import com.example.myapplication.util.formatAmountInput
import com.example.myapplication.util.parseAmountOrNull
import com.example.myapplication.util.sanitizeAmountInput
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.ui.viewmodel.WalletsViewModel
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.example.myapplication.ui.components.CardCornerRadius
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.IconCornerRadius
import com.example.myapplication.ui.components.StandardTransactionAmount
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.ui.components.transactionDisplayLabel
import com.example.myapplication.util.formatCurrencyOrMask
import com.example.myapplication.util.readableForegroundOn
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletManagementScreen(
    viewModel: WalletsViewModel,
    onOpenDrawer: () -> Unit,
    onOpenHistory: (walletId: String) -> Unit = {}
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val reservedByWallet by viewModel.walletReserved.collectAsStateWithLifecycle()
    val gaps by viewModel.balanceGaps.collectAsStateWithLifecycle()
    val gapByWallet = gaps.groupBy { it.walletId }.mapValues { (_, list) -> list.sumOf { it.amount } }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingWallet by remember { mutableStateOf<Wallet?>(null) }
    var viewingTransactionsWalletId by remember { mutableStateOf<String?>(null) }
    var deletingWallet by remember { mutableStateOf<Wallet?>(null) }
    var deletingWalletTxCount by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Wallets", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Wallet")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (monthlyData.wallets.isEmpty()) {
                item {
                    EmptyState("No wallets yet. Tap + to add your first wallet.")
                }
            }
            items(monthlyData.activeWallets) { wallet ->
                WalletItem(
                    wallet = wallet,
                    currentBalance = monthlyData.getWalletBalance(wallet.id),
                    currentMonthYear = monthlyData.monthYear,
                    reserved = if (wallet.isSavings) reservedByWallet[wallet.id] ?: 0.0 else null,
                    onEdit = { editingWallet = wallet },
                    onDelete = {
                        scope.launch {
                            deletingWalletTxCount = viewModel.getWalletTransactionCount(wallet.id)
                            deletingWallet = wallet
                        }
                    },
                    gapAmount = gapByWallet[wallet.id],
                    onOpenHistory = { onOpenHistory(wallet.id) },
                    onViewTransactions = { viewingTransactionsWalletId = wallet.id },
                    onArchive = { viewModel.archiveWallet(wallet.id) }
                )
            }
            val archivedWallets = monthlyData.wallets.filter { it.archived }
            if (archivedWallets.isNotEmpty()) {
                item {
                    Text(
                        "Archived",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(archivedWallets) { wallet ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { viewingTransactionsWalletId = wallet.id },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(wallet.name, fontWeight = FontWeight.Medium)
                                Text("History kept; hidden from new transactions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { viewModel.unarchiveWallet(wallet.id) }) {
                                Icon(Icons.Default.Unarchive, contentDescription = "Bring ${wallet.name} back")
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    deletingWalletTxCount = viewModel.getWalletTransactionCount(wallet.id)
                                    deletingWallet = wallet
                                }
                            }) { Icon(Icons.Default.Delete, contentDescription = "Delete ${wallet.name}") }
                        }
                    }
                }
            }
        }

        deletingWallet?.let { wallet ->
            ConfirmDeleteDialog(
                title = "Delete ${wallet.name}?",
                message = if (deletingWalletTxCount > 0) {
                    "This wallet has $deletingWalletTxCount transaction(s). Deleting it will also permanently delete those transactions, including transfers and loans, which changes other wallets' balances and debts. " +
                        "To keep the history, archive it instead (it must be empty). This cannot be undone."
                } else {
                    "This will permanently delete this wallet. This cannot be undone."
                },
                onConfirm = { viewModel.deleteWallet(wallet.id, deletingWalletTxCount > 0) },
                onDismiss = { deletingWallet = null }
            )
        }

        if (showAddDialog || editingWallet != null) {
            val initialBalanceValue = editingWallet?.let { monthlyData.getWalletBalance(it.id) } ?: 0.0
            WalletEditDialog(
                wallet = editingWallet,
                initialBalance = initialBalanceValue,
                onDismiss = {
                    showAddDialog = false
                    editingWallet = null
                },
                onConfirm = { name, balance, color, isSavings ->
                    if (editingWallet != null) {
                        viewModel.updateWallet(editingWallet!!.copy(name = name, colorHex = color, isSavings = isSavings), balance)
                    } else {
                        viewModel.addWallet(name, balance, color, "Wallet", isSavings)
                    }
                    showAddDialog = false
                    editingWallet = null
                }
            )
        }

        if (viewingTransactionsWalletId != null) {
            val wallet = monthlyData.wallets.find { it.id == viewingTransactionsWalletId }
            val transactions = monthlyData.transactions.filter { it.walletId == viewingTransactionsWalletId }
            
            WalletTransactionsDialog(
                walletName = wallet?.name ?: "Unknown",
                transactions = transactions,
                categories = monthlyData.categories,
                subcategories = monthlyData.subcategories,
                wallets = monthlyData.wallets,
                onDismiss = { viewingTransactionsWalletId = null }
            )
        }
    }
}

@Composable
fun WalletItem(
    wallet: Wallet,
    currentBalance: Double,
    currentMonthYear: String,
    /** Amount reserved by this wallet's savings pots, or null when it is not a savings wallet. */
    reserved: Double? = null,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onViewTransactions: () -> Unit,
    /** Sum of the wallet's unsettled untracked differences, null when there are none. */
    gapAmount: Double? = null,
    onOpenHistory: () -> Unit = {},
    /** Hides the wallet keeping its history; null hides the button. */
    onArchive: (() -> Unit)? = null
) {
    val color = colorFromHex(wallet.colorHex, MaterialTheme.colorScheme.primary)
    val isPrivacyMode = LocalPrivacyMode.current

    val anchorMonthStr = Instant.ofEpochMilli(wallet.creationTimestamp)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .format(DateTimeFormatter.ofPattern("yyyy-MM"))

    val isLegacy = currentMonthYear < anchorMonthStr

    Card(
        modifier = Modifier.fillMaxWidth().clickable { onViewTransactions() },
        shape = RoundedCornerShape(CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(IconCornerRadius),
                    color = color,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = readableForegroundOn(color))
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(wallet.name, fontWeight = FontWeight.Bold)
                        if (isLegacy) {
                            Spacer(Modifier.width(8.dp))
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
                    Text(
                        formatCurrencyOrMask(currentBalance, isPrivacyMode),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (gapAmount != null) {
                        Text(
                            "Untracked ${if (gapAmount > 0) "+" else ""}${formatCurrencyOrMask(gapAmount, isPrivacyMode)} · tap the history icon",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (reserved != null) {
                        Text(
                            "Savings wallet · ${formatCurrencyOrMask(reserved, isPrivacyMode)} reserved of ${formatCurrencyOrMask(currentBalance, isPrivacyMode)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (reserved > currentBalance + 0.004) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Row {
                IconButton(onClick = onOpenHistory) { Icon(Icons.Default.History, contentDescription = "Balance history") }
                IconButton(onClick = onViewTransactions) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Transactions") }
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                if (onArchive != null) {
                    IconButton(onClick = onArchive) { Icon(Icons.Default.Archive, contentDescription = "Archive") }
                }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
            }
        }
    }
}

@Composable
fun WalletTransactionsDialog(
    walletName: String,
    transactions: List<Transaction>,
    categories: List<Category>,
    subcategories: List<Subcategory>,
    wallets: List<Wallet>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transactions: $walletName") },
        text = {
            Box(modifier = Modifier.height(400.dp)) {
                if (transactions.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No transactions found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(transactions.sortedByDescending { it.dateTimestamp }) { transaction ->
                            val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(transaction.dateTimestamp), ZoneId.systemDefault())
                            val formatter = DateTimeFormatter.ofPattern("MMM dd, HH:mm")

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        transactionDisplayLabel(transaction, categories, wallets, subcategories),
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(date.format(formatter), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StandardTransactionAmount(transaction, style = MaterialTheme.typography.bodyMedium)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun WalletEditDialog(
    wallet: Wallet?,
    initialBalance: Double,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(wallet?.name ?: "") }
    var isSavings by remember { mutableStateOf(wallet?.isSavings ?: false) }
    var balance by remember { mutableStateOf(formatAmountInput(initialBalance)) }
    // A new wallet may start blank (0). When editing, blank is not an answer: it would silently set the balance to 0.
    val parsedBalance = if (balance.isBlank()) 0.0.takeIf { wallet == null } else parseAmountOrNull(balance, allowNegative = true)
    val colors = listOf(
        "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50",
        "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B"
    )
    var selectedColor by remember { mutableStateOf(wallet?.colorHex ?: colors[0]) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (wallet == null) "New Wallet" else "Edit Wallet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Wallet Name") })
                OutlinedTextField(
                    value = balance,
                    onValueChange = { input -> sanitizeAmountInput(input, allowNegative = true)?.let { balance = it } },
                    label = { Text("Balance") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Savings wallet")
                        Text(
                            "Part of its balance can be reserved for savings pots",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isSavings, onCheckedChange = { isSavings = it })
                }

                Text("Theme Color")
                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(colors) { color ->
                        val isSelected = selectedColor == color
                        Surface(
                            modifier = Modifier.size(36.dp).clickable { selectedColor = color },
                            shape = RoundedCornerShape(18.dp),
                            color = colorFromHex(color),
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, parsedBalance ?: return@Button, selectedColor, isSavings) },
                enabled = name.isNotBlank() && parsedBalance != null
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
