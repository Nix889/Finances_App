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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.util.colorFromHex
import com.example.myapplication.util.parseAmountOrNull
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.PotRuleType
import java.time.YearMonth
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.savings.PotSuggestion
import com.example.myapplication.data.savings.availableToSave
import com.example.myapplication.data.savings.expensesThisMonth
import com.example.myapplication.data.savings.isOverReserved
import com.example.myapplication.data.savings.spendableTotal
import com.example.myapplication.data.savings.suggestions
import com.example.myapplication.data.savings.isReached
import com.example.myapplication.data.savings.unreserved
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.viewmodel.SavingsViewModel
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.CurrencyConfig
import com.example.myapplication.util.formatCurrencyOrMask
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val ENTRY_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val POT_COLORS = listOf(
    "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50",
    "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B"
)

/**
 * Savings screen. Money is saved in **savings wallets** (flagged in the wallet menu) and divided
 * into **pots**: goal pots with a target, and open pots that simply grow. A pot's amount is the
 * sum of its dated entries; the part of a savings wallet's balance not claimed by pots stays
 * spendable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsScreen(
    viewModel: SavingsViewModel,
    onOpenDrawer: () -> Unit,
    onNavigateToWallets: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val pots by viewModel.savingPots.collectAsStateWithLifecycle()
    val balances by viewModel.potBalances.collectAsStateWithLifecycle()
    val reservedByWallet by viewModel.walletReserved.collectAsStateWithLifecycle()
    val isPrivacyMode = LocalPrivacyMode.current

    var showArchived by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var editingPot by remember { mutableStateOf<SavingPot?>(null) }
    var detailPotId by remember { mutableStateOf<String?>(null) }
    var amountDialog by remember { mutableStateOf<Pair<SavingPot, Boolean>?>(null) } // pot to (isAllocate)
    var deletingPot by remember { mutableStateOf<SavingPot?>(null) }
    var archivingPot by remember { mutableStateOf<SavingPot?>(null) }

    val entries by viewModel.savingEntries.collectAsStateWithLifecycle()
    val savingsWallets = monthlyData.wallets.filter { it.isSavings }
    val visiblePots = pots.filter { showArchived || !it.archived }

    // "What could I still save this month?" - only meaningful for the real current month, because
    // applied suggestions are recorded in that month.
    val isCurrentMonth = monthlyData.monthYear == YearMonth.now().toString()
    val available = availableToSave(
        spendableTotal(monthlyData, reservedByWallet),
        monthlyData.getTotalExpenseBudget(),
        expensesThisMonth(monthlyData)
    )
    val monthSuggestions = if (isCurrentMonth) suggestions(pots, balances, entries, monthlyData.monthYear, available) else emptyList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Savings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Menu") }
                },
                actions = {
                    if (pots.any { it.archived }) {
                        TextButton(onClick = { showArchived = !showArchived }) {
                            Text(if (showArchived) "Hide archived" else "Show archived")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (savingsWallets.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { creating = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("New pot") }
                )
            }
        }
    ) { padding ->
        if (savingsWallets.isEmpty()) {
            Column(
                modifier = Modifier.padding(padding).padding(24.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                EmptyState("No savings wallet yet.")
                Text(
                    "Savings live in a normal wallet that you flag as a savings wallet. Open Wallets, edit (or create) the " +
                        "wallet where your savings are, and turn on \"Savings wallet\". Then create pots here to divide it.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(onClick = onNavigateToWallets, modifier = Modifier.fillMaxWidth()) { Text("Open Wallets") }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(savingsWallets, key = { "wallet-${it.id}" }) { wallet ->
                    WalletSavingsSummary(
                        wallet = wallet,
                        balance = monthlyData.getWalletBalance(wallet.id),
                        reserved = reservedByWallet[wallet.id] ?: 0.0,
                        isPrivacyMode = isPrivacyMode
                    )
                }

                if (monthSuggestions.isNotEmpty()) {
                    item(key = "suggestions") {
                        SuggestionsCard(
                            suggestions = monthSuggestions,
                            availableToSave = available,
                            isPrivacyMode = isPrivacyMode,
                            onApply = { chosen ->
                                viewModel.applySuggestions(chosen, "Suggested saving")
                            }
                        )
                    }
                }

                if (visiblePots.isEmpty()) {
                    item { EmptyState("No pots yet. Tap \"New pot\" to start.") }
                }

                items(visiblePots, key = { it.id }) { pot ->
                    PotCard(
                        pot = pot,
                        balance = balances[pot.id] ?: 0.0,
                        walletName = monthlyData.wallets.find { it.id == pot.walletId }?.name ?: "Unknown wallet",
                        isPrivacyMode = isPrivacyMode,
                        onClick = { detailPotId = pot.id }
                    )
                }
            }
        }
    }

    // ---- dialogs and sheets ------------------------------------------------------------------
    if (creating) {
        PotEditDialog(
            pot = null,
            savingsWallets = savingsWallets,
            onDismiss = { creating = false },
            onConfirm = { viewModel.savePot(it); creating = false }
        )
    }
    editingPot?.let { pot ->
        PotEditDialog(
            pot = pot,
            savingsWallets = savingsWallets,
            onDismiss = { editingPot = null },
            onConfirm = { viewModel.savePot(it); editingPot = null }
        )
    }

    detailPotId?.let { id ->
        val pot = pots.find { it.id == id }
        if (pot == null) {
            detailPotId = null
        } else {
            val entries by viewModel.entriesForPot(id).collectAsStateWithLifecycle(initialValue = emptyList())
            PotDetailSheet(
                pot = pot,
                balance = balances[pot.id] ?: 0.0,
                entries = entries,
                isPrivacyMode = isPrivacyMode,
                onDismiss = { detailPotId = null },
                onAllocate = { amountDialog = pot to true },
                onWithdraw = { amountDialog = pot to false },
                onEdit = { editingPot = pot },
                onArchive = { archivingPot = pot },
                onRestore = { viewModel.restorePot(pot.id) },
                onDelete = { deletingPot = pot }
            )
        }
    }

    amountDialog?.let { (pot, isAllocate) ->
        val balance = balances[pot.id] ?: 0.0
        PotAmountDialog(
            title = if (isAllocate) "Reserve for ${pot.name}" else "Release from ${pot.name}",
            hint = if (isAllocate) "Reserves part of ${monthlyData.wallets.find { it.id == pot.walletId }?.name ?: "the wallet"} for this pot. Nothing is moved between wallets."
            else "Makes the money spendable again. Available in this pot: ${formatCurrencyOrMask(balance, isPrivacyMode)}",
            confirmLabel = if (isAllocate) "Reserve" else "Release",
            maxAmount = if (isAllocate) null else balance,
            onDismiss = { amountDialog = null },
            onConfirm = { amount, note ->
                if (isAllocate) viewModel.allocateToPot(pot.id, amount, note) else viewModel.withdrawFromPot(pot.id, amount, note)
                amountDialog = null
            }
        )
    }

    archivingPot?.let { pot ->
        ConfirmDeleteDialog(
            title = "Archive ${pot.name}?",
            message = "Any money still in this pot is released back to the wallet's spendable part. The history is kept.",
            confirmLabel = "Archive",
            onConfirm = { viewModel.archivePot(pot.id); archivingPot = null; detailPotId = null },
            onDismiss = { archivingPot = null }
        )
    }
    deletingPot?.let { pot ->
        ConfirmDeleteDialog(
            title = "Delete ${pot.name}?",
            message = "This permanently deletes the pot and its history. This cannot be undone.",
            onConfirm = { viewModel.deletePot(pot.id); deletingPot = null; detailPotId = null },
            onDismiss = { deletingPot = null }
        )
    }
}

@Composable
private fun WalletSavingsSummary(wallet: Wallet, balance: Double, reserved: Double, isPrivacyMode: Boolean) {
    val over = isOverReserved(balance, reserved)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (over) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(wallet.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(formatCurrencyOrMask(balance, isPrivacyMode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Reserved in pots", style = MaterialTheme.typography.bodyMedium)
                Text(formatCurrencyOrMask(reserved, isPrivacyMode), style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Spendable", style = MaterialTheme.typography.bodyMedium)
                Text(formatCurrencyOrMask(unreserved(balance, reserved), isPrivacyMode), style = MaterialTheme.typography.bodyMedium)
            }
            if (over) {
                Text(
                    "Your pots reserve more than this wallet holds. Transfer money in or release some from a pot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun PotCard(pot: SavingPot, balance: Double, walletName: String, isPrivacyMode: Boolean, onClick: () -> Unit) {
    val color = remember(pot.colorHex) { colorFromHex(pot.colorHex, Color(0xFF4CAF50)) }
    val reached = isReached(pot, balance)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.2f), modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(CategoryIcons.getIconByName(pot.iconName), contentDescription = null, tint = color)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(pot.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (reached) AssistChipLike("Reached", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                        if (pot.archived) AssistChipLike("Archived", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        if (pot.kind == PotKind.GOAL) "Goal · $walletName" else "Open pot · $walletName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(formatCurrencyOrMask(balance, isPrivacyMode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            val target = pot.targetAmount
            if (pot.kind == PotKind.GOAL && target != null && target > 0.0) {
                LinearProgressIndicator(
                    progress = { (balance / target).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = color,
                    trackColor = color.copy(alpha = 0.15f),
                    strokeCap = StrokeCap.Round
                )
                Text(
                    "${formatCurrencyOrMask(balance, isPrivacyMode)} of ${formatCurrencyOrMask(target, isPrivacyMode)} · " +
                        if (reached) "goal reached" else "${formatCurrencyOrMask(maxOf(0.0, target - balance), isPrivacyMode)} to go",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AssistChipLike(text: String, container: Color, content: Color) {
    Surface(color = container, shape = RoundedCornerShape(4.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PotDetailSheet(
    pot: SavingPot,
    balance: Double,
    entries: List<SavingEntry>,
    isPrivacyMode: Boolean,
    onDismiss: () -> Unit,
    onAllocate: () -> Unit,
    onWithdraw: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(pot.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(formatCurrencyOrMask(balance, isPrivacyMode), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (!pot.archived) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onAllocate, modifier = Modifier.weight(1f)) { Text("Reserve") }
                    OutlinedButton(onClick = onWithdraw, enabled = balance > 0.0, modifier = Modifier.weight(1f)) { Text("Release") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Edit") }
                    TextButton(onClick = onArchive, modifier = Modifier.weight(1f)) { Text("Archive") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onRestore, modifier = Modifier.weight(1f)) { Text("Restore") }
                    TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            HorizontalDivider()
            Text("History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (entries.isEmpty()) {
                Text("No entries yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(entries, key = { it.id }) { entry -> EntryRow(entry, isPrivacyMode) }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(entry: SavingEntry, isPrivacyMode: Boolean) {
    val date = Instant.ofEpochMilli(entry.timestamp).atZone(ZoneId.systemDefault()).toLocalDate().format(ENTRY_DATE_FORMAT)
    val label = when (entry.source) {
        EntrySource.ALLOCATION -> "Reserved"
        EntrySource.WITHDRAWAL -> "Released"
        EntrySource.GAIN -> "Gain"
        EntrySource.SUGGESTION -> "Suggested saving"
        EntrySource.ADJUSTMENT -> "Adjustment"
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label + if (entry.transactionId != null) " (from a transaction)" else "", style = MaterialTheme.typography.bodyMedium)
            Text(
                date + if (entry.note.isNotBlank()) " · ${entry.note}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            (if (entry.amount >= 0) "+" else "") + formatCurrencyOrMask(entry.amount, isPrivacyMode),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = if (entry.amount >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun PotAmountDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    maxAmount: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = parseAmountOrNull(amountText)
    val valid = amount != null && amount > 0.0 && (maxAmount == null || amount <= maxAmount + 0.004)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount (${CurrencyConfig.symbol})") },
                    singleLine = true,
                    isError = amount != null && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { onConfirm(amount ?: 0.0, note.trim()) }, enabled = valid) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PotEditDialog(
    pot: SavingPot?,
    savingsWallets: List<Wallet>,
    onDismiss: () -> Unit,
    onConfirm: (SavingPot) -> Unit
) {
    var name by remember { mutableStateOf(pot?.name ?: "") }
    var kind by remember { mutableStateOf(pot?.kind ?: PotKind.GOAL) }
    var targetText by remember { mutableStateOf(pot?.targetAmount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var walletId by remember { mutableStateOf(pot?.walletId ?: savingsWallets.firstOrNull()?.id ?: "") }
    var iconName by remember { mutableStateOf(pot?.iconName ?: "Savings") }
    var colorHex by remember { mutableStateOf(pot?.colorHex ?: POT_COLORS[9]) }
    var ruleType by remember { mutableStateOf(pot?.ruleType ?: PotRuleType.NONE) }
    var ruleText by remember { mutableStateOf(pot?.ruleValue?.takeIf { it > 0.0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    val ruleValue = parseAmountOrNull(ruleText)
    val ruleValid = ruleType == PotRuleType.NONE || (ruleValue != null && ruleValue > 0.0 &&
        (ruleType == PotRuleType.MONTHLY_FIXED || ruleValue <= 100.0))
    val target = parseAmountOrNull(targetText)
    val valid = ruleValid && name.isNotBlank() && walletId.isNotBlank() && (kind == PotKind.OPEN || (target != null && target > 0.0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (pot == null) "New pot" else "Edit pot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)

                Text("Type", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == PotKind.GOAL, onClick = { kind = PotKind.GOAL }, label = { Text("Goal (with target)") })
                    FilterChip(selected = kind == PotKind.OPEN, onClick = { kind = PotKind.OPEN }, label = { Text("Open (no target)") })
                }
                if (kind == PotKind.GOAL) {
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = it },
                        label = { Text("Target amount (${CurrencyConfig.symbol})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }

                Text("Savings wallet", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(savingsWallets) { w ->
                        FilterChip(
                            selected = walletId == w.id,
                            // A pot with history stays in its wallet: moving it would change both wallets' reserved amounts.
                            enabled = pot == null || pot.walletId == w.id,
                            onClick = { walletId = w.id },
                            label = { Text(w.name) }
                        )
                    }
                }

                Text("Suggest saving into this pot", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PotRuleType.values().toList()) { type ->
                        FilterChip(
                            selected = ruleType == type,
                            onClick = { ruleType = type },
                            label = {
                                Text(
                                    when (type) {
                                        PotRuleType.NONE -> "Never"
                                        PotRuleType.INCOME_PERCENT -> "% of each income"
                                        PotRuleType.LEFTOVER_PERCENT -> "% of what's left"
                                        PotRuleType.MONTHLY_FIXED -> "Fixed per month"
                                    }
                                )
                            }
                        )
                    }
                }
                if (ruleType != PotRuleType.NONE) {
                    OutlinedTextField(
                        value = ruleText,
                        onValueChange = { ruleText = it },
                        label = { Text(if (ruleType == PotRuleType.MONTHLY_FIXED) "Amount per month (${CurrencyConfig.symbol})" else "Percent (0-100)") },
                        singleLine = true,
                        isError = !ruleValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    Text(
                        when (ruleType) {
                            PotRuleType.INCOME_PERCENT -> "After you record an income, the app asks whether to reserve this share."
                            PotRuleType.LEFTOVER_PERCENT -> "A share of what is left after this month's expense budget; offered on this screen."
                            else -> "Offered every month on this screen. You always confirm; nothing happens silently."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text("Colour", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(POT_COLORS) { c ->
                        Surface(
                            modifier = Modifier.size(32.dp).clickable { colorHex = c },
                            shape = RoundedCornerShape(16.dp),
                            color = colorFromHex(c),
                            border = if (colorHex == c) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {}
                    }
                }

                Text("Icon", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoryIcons.iconList) { (iconKey, vector) ->
                        FilterChip(
                            selected = iconName == iconKey,
                            onClick = { iconName = iconKey },
                            label = { Icon(vector, contentDescription = iconKey, modifier = Modifier.size(20.dp)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    val base = pot ?: SavingPot(name = name, walletId = walletId)
                    onConfirm(
                        base.copy(
                            name = name,
                            kind = kind,
                            targetAmount = if (kind == PotKind.GOAL) target else null,
                            walletId = walletId,
                            iconName = iconName,
                            colorHex = colorHex,
                            ruleType = ruleType,
                            ruleValue = if (ruleType == PotRuleType.NONE) 0.0 else ruleValue ?: 0.0
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** "Suggested this month": one row per pot with a rule; each can be unchecked, then applied together. */
@Composable
private fun SuggestionsCard(
    suggestions: List<PotSuggestion>,
    availableToSave: Double,
    isPrivacyMode: Boolean,
    onApply: (Map<String, Double>) -> Unit
) {
    val selected = remember(suggestions.map { it.pot.id to it.remaining }) {
        mutableStateMapOf<String, Boolean>().apply { suggestions.forEach { put(it.pot.id, true) } }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Suggested this month", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "You could still put aside about ${formatCurrencyOrMask(availableToSave, isPrivacyMode)} after this month's expense budget.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            suggestions.forEach { s ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = selected[s.pot.id] == true, onCheckedChange = { selected[s.pot.id] = it })
                    Column(Modifier.weight(1f)) {
                        Text(s.pot.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            when (s.pot.ruleType) {
                                PotRuleType.LEFTOVER_PERCENT -> "${s.pot.ruleValue.toInt()}% of what's left"
                                PotRuleType.MONTHLY_FIXED -> "fixed monthly amount"
                                else -> ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(formatCurrencyOrMask(s.remaining, isPrivacyMode), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = { onApply(suggestions.filter { selected[it.pot.id] == true }.associate { it.pot.id to it.remaining }) },
                enabled = suggestions.any { selected[it.pot.id] == true },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Reserve selected") }
        }
    }
}
