package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.balance.BalanceSegment
import com.example.myapplication.data.balance.CheckpointImpact
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.MonthStepper
import com.example.myapplication.ui.viewmodel.WalletHistoryViewModel
import com.example.myapplication.util.formatAmountInput
import com.example.myapplication.util.formatCurrencyOrMask
import com.example.myapplication.util.parseAmountOrNull
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val MONTH_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yyyy")

private fun YearMonth.label(): String = format(MONTH_LABEL)

/** What the hub is asking the user right now. */
private sealed interface HistoryDialog {
    /** Add a checkpoint ([existingMonth] null) or change the value of an existing one. */
    data class Edit(val existingMonth: String?, val initialBalance: Double, val defaultMonth: YearMonth) : HistoryDialog
    data class ConfirmSet(val month: String, val balance: Double, val impact: CheckpointImpact) : HistoryDialog
    data class ConfirmRemove(val month: String, val impact: CheckpointImpact) : HistoryDialog
}

/**
 * Per-wallet "Balance history": the wallet's balance checkpoints and, between them, what the recorded
 * transactions explain versus what the next checkpoint says. An untracked difference can be settled
 * with one tap (an ADJUSTMENT, which statistics do not count as income or expense). Old transactions are
 * entered with the regular batch entry screen, preset to this wallet and period.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletHistoryScreen(
    walletId: String,
    viewModel: WalletHistoryViewModel,
    onNavigateBack: () -> Unit,
    onAddTransactions: (walletId: String, month: String) -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val timeline by viewModel.timeline.collectAsStateWithLifecycle()
    val isPrivacyMode = LocalPrivacyMode.current
    val wallet = monthlyData.wallets.find { it.id == walletId }
    val checkpoints = timeline.checkpointsOf(walletId)
    val segments = timeline.segments(walletId)
    val first = timeline.firstCheckpointMonth(walletId)
    var dialog by remember { mutableStateOf<HistoryDialog?>(null) }

    fun money(value: Double) = formatCurrencyOrMask(value, isPrivacyMode)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Balance history${wallet?.let { " · ${it.name}" }.orEmpty()}", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    dialog = HistoryDialog.Edit(null, 0.0, first?.minusMonths(1) ?: YearMonth.now())
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add starting balance") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.padding(innerPadding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "A starting balance says how much this wallet held at the start of a month. Everything after it is " +
                        "worked out from your transactions, so entering older transactions never changes today's balance. " +
                        "If a later starting balance disagrees with the transactions in between, the difference is shown here " +
                        "and can be settled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (checkpoints.isEmpty()) {
                item { EmptyState("This wallet has no starting balance yet.") }
            }

            if (first != null) {
                item {
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Before ${first.label()}", fontWeight = FontWeight.Bold)
                            Text(
                                "Balances before this month are worked out backward from the starting balance and are not verified.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { dialog = HistoryDialog.Edit(null, 0.0, first.minusMonths(1)) }) {
                                    Text("Add earlier starting balance")
                                }
                                TextButton(onClick = { onAddTransactions(walletId, first.minusMonths(1).toString()) }) {
                                    Text("Add transactions")
                                }
                            }
                        }
                    }
                }
            }

            items(segments, key = { "${it.walletId}-${it.from}" }) { segment ->
                SegmentCard(
                    segment = segment,
                    canRemove = checkpoints.size > 1,
                    money = ::money,
                    onEdit = { dialog = HistoryDialog.Edit(segment.from.toString(), segment.opening, segment.from) },
                    onRemove = {
                        dialog = HistoryDialog.ConfirmRemove(segment.from.toString(), viewModel.impactOfRemove(walletId, segment.from.toString()))
                    },
                    onSettle = { segment.to?.let { to -> viewModel.settleGap(BalanceGap(walletId, segment.from, to, segment.gap)) } },
                    onAddTransactions = { segment.to?.let { to -> onAddTransactions(walletId, to.minusMonths(1).toString()) } }
                )
            }
            // Room for the floating button.
            item { androidx.compose.foundation.layout.Spacer(Modifier.height(88.dp)) }
        }
    }

    when (val d = dialog) {
        null -> Unit
        is HistoryDialog.Edit -> CheckpointDialog(
            existingMonth = d.existingMonth,
            initialBalance = d.initialBalance,
            defaultMonth = d.defaultMonth,
            onDismiss = { dialog = null },
            onConfirm = { month, balance ->
                val impact = viewModel.impactOfSet(walletId, month, balance)
                if (impact.changesCurrentBalance) {
                    dialog = HistoryDialog.ConfirmSet(month, balance, impact)
                } else {
                    viewModel.setCheckpoint(walletId, month, balance)
                    dialog = null
                }
            }
        )
        is HistoryDialog.ConfirmSet -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Change today's balance?") },
            text = {
                Text(
                    "Setting ${YearMonth.parse(d.month).label()} to ${money(d.balance)} changes this wallet's balance for the current month " +
                        "from ${money(d.impact.before ?: 0.0)} to ${money(d.impact.after ?: 0.0)}."
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.setCheckpoint(walletId, d.month, d.balance); dialog = null }) { Text("Change it") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
        )
        is HistoryDialog.ConfirmRemove -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Remove starting balance?") },
            text = {
                Text(
                    "Remove the starting balance for ${YearMonth.parse(d.month).label()}?" +
                        if (d.impact.changesCurrentBalance) {
                            " This changes the balance for the current month from ${money(d.impact.before ?: 0.0)} to ${money(d.impact.after ?: 0.0)}."
                        } else ""
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.removeCheckpoint(walletId, d.month); dialog = null }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SegmentCard(
    segment: BalanceSegment,
    canRemove: Boolean,
    money: (Double) -> String,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onSettle: () -> Unit,
    onAddTransactions: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Starting balance · ${segment.from.label()}", fontWeight = FontWeight.Bold)
                    Text(money(segment.opening), style = MaterialTheme.typography.titleMedium)
                }
                Row {
                    IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit starting balance") }
                    if (canRemove) {
                        IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, contentDescription = "Remove starting balance") }
                    }
                }
            }

            val to = segment.to
            if (to == null) {
                Text(
                    "From ${segment.from.label()} on, the balance follows your recorded transactions (net ${money(segment.recordedNet)}).",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text("Until ${to.label()}", style = MaterialTheme.typography.labelLarge)
                Text("Recorded transactions: ${money(segment.recordedNet)}", style = MaterialTheme.typography.bodySmall)
                Text("They explain: ${money(segment.expectedAtEnd)}", style = MaterialTheme.typography.bodySmall)
                Text("Next starting balance says: ${money(segment.asserted ?: 0.0)}", style = MaterialTheme.typography.bodySmall)
                if (segment.hasGap) {
                    Text(
                        "Untracked difference: ${if (segment.gap > 0) "+" else ""}${money(segment.gap)}",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onSettle) { Text("Settle as adjustment") }
                        OutlinedButton(onClick = onAddTransactions) { Text("Add transactions") }
                    }
                } else {
                    Text("Everything adds up.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onAddTransactions) { Text("Add transactions for this period") }
                }
            }
        }
    }
}

@Composable
private fun CheckpointDialog(
    existingMonth: String?,
    initialBalance: Double,
    defaultMonth: YearMonth,
    onDismiss: () -> Unit,
    onConfirm: (month: String, balance: Double) -> Unit
) {
    var month by remember { mutableStateOf(existingMonth ?: defaultMonth.toString()) }
    var text by remember { mutableStateOf(if (existingMonth != null) formatAmountInput(initialBalance) else "") }
    val parsed = parseAmountOrNull(text, allowNegative = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existingMonth != null) "Edit starting balance" else "Add starting balance") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (existingMonth == null) {
                    Text("At the start of:", style = MaterialTheme.typography.labelLarge)
                    MonthStepper(monthYear = month, onMonthChange = { month = it })
                } else {
                    Text("At the start of ${YearMonth.parse(month).label()}", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Balance") },
                    singleLine = true,
                    isError = text.isNotBlank() && parsed == null,
                    supportingText = if (text.isNotBlank() && parsed == null) {
                        { Text("Enter a valid amount") }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(month, parsed ?: return@Button) }, enabled = parsed != null) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
