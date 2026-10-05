package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.recurring.DueOccurrence
import com.example.myapplication.data.recurring.RECURRING_TYPES
import com.example.myapplication.ui.components.CardCornerRadius
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.ui.viewmodel.RecurringUiState
import com.example.myapplication.ui.viewmodel.RecurringViewModel
import com.example.myapplication.ui.viewmodel.RuleRow
import com.example.myapplication.util.formatCurrencyOrMask
import com.example.myapplication.util.parseAmountOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val DATE_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")
private val MONTH_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")

/**
 * Recurring items are suggestions: this screen lists what is due (add, adjust or skip each, or add
 * them all after confirming) and manages the monthly rules. Nothing is recorded without a tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringScreen(
    viewModel: RecurringViewModel,
    fromTransactionId: String? = null,
    onOpenDrawer: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val draftIsNew by viewModel.draftIsNew.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<RecurringRule?>(null) }
    var adjusting by remember { mutableStateOf<DueOccurrence?>(null) }
    var confirmAll by remember { mutableStateOf(false) }

    LaunchedEffect(fromTransactionId) {
        if (fromTransactionId != null) viewModel.startFromTransaction(fromTransactionId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recurring", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Menu") } }
            )
        },
        floatingActionButton = {
            if (state.wallets.isNotEmpty()) {
                FloatingActionButton(onClick = { viewModel.startNew(state.wallets.first().id) }) {
                    Icon(Icons.Default.Add, contentDescription = "Add recurring item")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "These are suggestions. Nothing is added until you confirm it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.due.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Due now",
                        action = {
                            if (state.due.size > 1) TextButton(onClick = { confirmAll = true }) { Text("Add all") }
                        }
                    )
                }
                items(state.due, key = { it.key }) { occurrence ->
                    DueItemCard(
                        occurrence = occurrence,
                        walletName = state.wallets.firstOrNull { it.id == occurrence.rule.walletId }?.name.orEmpty(),
                        showMonth = true,
                        onAdd = { viewModel.add(occurrence) },
                        onAdjust = { adjusting = occurrence },
                        onSkip = { viewModel.skip(occurrence) }
                    )
                }
            }
            item { SectionHeader(title = "Monthly items") }
            if (state.rules.isEmpty()) {
                item { EmptyState("No recurring items yet. Tap + to add rent, a subscription or your salary.") }
            }
            items(state.rules, key = { it.rule.id }) { row ->
                RuleCard(
                    row = row,
                    walletName = state.wallets.firstOrNull { it.id == row.rule.walletId }?.name.orEmpty(),
                    onEdit = { viewModel.edit(row.rule) },
                    onPausedChange = { viewModel.setPaused(row.rule, it) },
                    onDelete = { deleting = row.rule }
                )
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    draft?.let { rule ->
        RuleFormDialog(
            initial = rule,
            isNew = draftIsNew,
            state = state,
            isValid = viewModel::isValid,
            onSave = viewModel::save,
            onDismiss = viewModel::dismissForm
        )
    }
    adjusting?.let { occurrence ->
        AdjustDueDialog(
            occurrence = occurrence,
            onConfirm = { amount, date -> viewModel.add(occurrence, amount, date); adjusting = null },
            onDismiss = { adjusting = null }
        )
    }
    deleting?.let { rule ->
        ConfirmDeleteDialog(
            title = "Delete recurring item?",
            message = "\"${rule.concept.ifBlank { "This item" }}\" will no longer be suggested. Transactions you already added stay.",
            onConfirm = { viewModel.delete(rule) },
            onDismiss = { deleting = null }
        )
    }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Add ${state.due.size} items?") },
            text = { Text("Each one is added as suggested, with its own date. You can undo this right after.") },
            confirmButton = { TextButton(onClick = { viewModel.addAll(); confirmAll = false }) { Text("Add all") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.skipAll(); confirmAll = false }) { Text("Skip all") }
                    TextButton(onClick = { confirmAll = false }) { Text("Cancel") }
                }
            }
        )
    }
}

// ---- shared with the dashboard ------------------------------------------------------------------

/** A due recurring item with its three choices; shown on the Recurring screen and on Home. */
@Composable
fun DueItemCard(
    occurrence: DueOccurrence,
    walletName: String,
    showMonth: Boolean,
    onAdd: () -> Unit,
    onAdjust: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val privacy = LocalPrivacyMode.current
    val rule = occurrence.rule
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(rule.concept.ifBlank { rule.type.label() }, fontWeight = FontWeight.Bold)
                    val whenText = if (showMonth) occurrence.date.format(DATE_LABEL) else occurrence.date.format(DateTimeFormatter.ofPattern("d MMM"))
                    Text(
                        listOf(whenText, walletName).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(formatCurrencyOrMask(rule.amount, privacy), fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onAdd) { Text("Add") }
                OutlinedButton(onClick = onAdjust) { Text("Adjust") }
                TextButton(onClick = onSkip) { Text("Skip") }
            }
        }
    }
}

/** Add a due item with another amount or date. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdjustDueDialog(
    occurrence: DueOccurrence,
    onConfirm: (amount: Double, date: LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    var amountText by remember { mutableStateOf(formatEditable(occurrence.rule.amount)) }
    var date by remember { mutableStateOf(occurrence.date) }
    var showPicker by remember { mutableStateOf(false) }
    val amount = parseAmountOrNull(amountText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(occurrence.rule.concept.ifBlank { "Recurring item" }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount") },
                    isError = amount == null || amount <= 0.0,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedButton(onClick = { showPicker = true }) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(date.format(DATE_LABEL))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = amount != null && amount > 0.0, onClick = { onConfirm(amount ?: return@TextButton, date) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (showPicker) {
        DatePickerSheet(initial = date, onPick = { date = it; showPicker = false }, onDismiss = { showPicker = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerSheet(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) { DatePicker(state = state) }
}

private fun TransactionType.label() = when (this) {
    TransactionType.INCOME -> "Income"
    TransactionType.TRANSFER -> "Transfer"
    else -> "Expense"
}

private fun formatEditable(amount: Double): String =
    if (amount == 0.0) "" else amount.toBigDecimal().stripTrailingZeros().toPlainString()

// ---- rules ----------------------------------------------------------------------------------------

@Composable
private fun RuleCard(
    row: RuleRow,
    walletName: String,
    onEdit: () -> Unit,
    onPausedChange: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val privacy = LocalPrivacyMode.current
    val rule = row.rule
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit),
        shape = RoundedCornerShape(CardCornerRadius)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(rule.concept.ifBlank { rule.type.label() }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(formatCurrencyOrMask(rule.amount, privacy), fontWeight = FontWeight.Bold)
            }
            Text(
                "${rule.type.label()} · day ${rule.dayOfMonth} of every month" + if (walletName.isNotBlank()) " · $walletName" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                when {
                    rule.paused -> "Paused"
                    row.next != null -> "Next: ${row.next.format(DATE_LABEL)}"
                    else -> "Ended"
                },
                style = MaterialTheme.typography.bodySmall
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = !rule.paused, onCheckedChange = { onPausedChange(!it) })
                    Spacer(Modifier.width(8.dp))
                    Text(if (rule.paused) "Paused" else "Active", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RuleFormDialog(
    initial: RecurringRule,
    isNew: Boolean,
    state: RecurringUiState,
    isValid: (RecurringRule) -> Boolean,
    onSave: (RecurringRule) -> Unit,
    onDismiss: () -> Unit
) {
    var type by remember { mutableStateOf(initial.type) }
    var amountText by remember { mutableStateOf(formatEditable(initial.amount)) }
    var walletId by remember { mutableStateOf(initial.walletId) }
    var toWalletId by remember { mutableStateOf(initial.toWalletId) }
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var subCategoryId by remember { mutableStateOf(initial.subCategoryId) }
    var concept by remember { mutableStateOf(initial.concept) }
    var note by remember { mutableStateOf(initial.note) }
    var dayText by remember { mutableStateOf(initial.dayOfMonth.toString()) }
    var startMonth by remember { mutableStateOf(YearMonth.parse(initial.startMonth)) }
    var endDate by remember { mutableStateOf(initial.endDate?.let { LocalDate.parse(it) }) }
    var showEndPicker by remember { mutableStateOf(false) }

    val amount = parseAmountOrNull(amountText)
    val day = dayText.toIntOrNull()
    val candidate = initial.copy(
        type = type,
        amount = amount ?: 0.0,
        walletId = walletId,
        toWalletId = toWalletId.takeIf { type == TransactionType.TRANSFER },
        categoryId = if (type == TransactionType.TRANSFER) "" else categoryId,
        subCategoryId = subCategoryId.takeIf { type != TransactionType.TRANSFER && categoryId.isNotEmpty() },
        concept = concept.trim(),
        note = note.trim(),
        dayOfMonth = day ?: 0,
        startMonth = startMonth.toString(),
        endDate = endDate?.toString()
    )
    val canSave = isValid(candidate)
    val categories = state.categories.filter { it.type == type }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New recurring item" else "Edit recurring item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RECURRING_TYPES.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t; categoryId = ""; subCategoryId = null },
                            label = { Text(t.label()) }
                        )
                    }
                }
                OutlinedTextField(
                    value = concept, onValueChange = { concept = it }, label = { Text("Name (e.g. Rent)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText, onValueChange = { amountText = it }, label = { Text("Amount") },
                    isError = amountText.isNotEmpty() && (amount == null || amount <= 0.0),
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Text(if (type == TransactionType.TRANSFER) "From wallet" else "Wallet", style = MaterialTheme.typography.labelLarge)
                ChipRow { state.wallets.forEach { w -> FilterChip(selected = walletId == w.id, onClick = { walletId = w.id }, label = { Text(w.name) }) } }
                if (type == TransactionType.TRANSFER) {
                    Text("To wallet", style = MaterialTheme.typography.labelLarge)
                    ChipRow {
                        state.wallets.filter { it.id != walletId }.forEach { w ->
                            FilterChip(selected = toWalletId == w.id, onClick = { toWalletId = w.id }, label = { Text(w.name) })
                        }
                    }
                } else {
                    Text("Category", style = MaterialTheme.typography.labelLarge)
                    ChipRow {
                        categories.forEach { c ->
                            FilterChip(selected = categoryId == c.id, onClick = { categoryId = c.id; subCategoryId = null }, label = { Text(c.name) })
                        }
                    }
                    val subs = state.subcategories.filter { it.categoryId == categoryId }
                    if (subs.isNotEmpty()) {
                        ChipRow {
                            subs.forEach { s ->
                                FilterChip(selected = subCategoryId == s.id, onClick = { subCategoryId = s.id }, label = { Text(s.name) })
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = dayText, onValueChange = { dayText = it.filter(Char::isDigit).take(2) },
                    label = { Text("Day of the month (1-31)") }, singleLine = true,
                    isError = day == null || day !in 1..31,
                    supportingText = { if ((day ?: 0) > 28) Text("In shorter months it falls on the last day.") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Text("Starts", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { startMonth = startMonth.minusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Earlier month") }
                    Text(startMonth.format(MONTH_LABEL), modifier = Modifier.weight(1f))
                    IconButton(onClick = { startMonth = startMonth.plusMonths(1) }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Later month") }
                }
                Text("Ends", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showEndPicker = true }) { Text(endDate?.format(DATE_LABEL) ?: "Never") }
                    if (endDate != null) TextButton(onClick = { endDate = null }) { Text("Never") }
                }
                OutlinedTextField(
                    value = note, onValueChange = { note = it }, label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(enabled = canSave, onClick = { onSave(candidate) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
    if (showEndPicker) {
        DatePickerSheet(initial = endDate ?: LocalDate.now(), onPick = { endDate = it; showEndPicker = false }, onDismiss = { showEndPicker = false })
    }
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
