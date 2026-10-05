package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.util.colorFromHex
import com.example.myapplication.ui.components.CardCornerRadius
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.ExpenseColor
import com.example.myapplication.ui.components.IncomeColor
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.stats.personLoanBalance
import com.example.myapplication.ui.viewmodel.LoansViewModel
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.formatCurrencyOrMask
import com.example.myapplication.util.readableForegroundOn
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanManagementScreen(
    viewModel: LoansViewModel,
    onOpenDrawer: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val allLoanTransactions by viewModel.allLoanTransactions.collectAsStateWithLifecycle()
    var showAddPersonDialog by remember { mutableStateOf(false) }
    var deletingPerson by remember { mutableStateOf<Person?>(null) }
    var viewingPersonHistory by remember { mutableStateOf<Person?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Loans & Debts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddPersonDialog = true }) {
                Icon(Icons.Default.PersonAdd, contentDescription = "Add Person")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // Overview Summary
            LoanSummaryCard(monthlyData.persons, allLoanTransactions)

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    SectionHeader(
                        title = "People",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                if (monthlyData.persons.isEmpty()) {
                    item {
                        EmptyState("No people yet. Tap + to track a loan or debt with someone.")
                    }
                }
                items(monthlyData.persons) { person ->
                    val balance = personLoanBalance(person.id, allLoanTransactions)

                    PersonItem(
                        person = person,
                        balance = balance,
                        onClick = { viewingPersonHistory = person },
                        onDelete = { deletingPerson = person }
                    )
                }
            }
        }
    }

    if (showAddPersonDialog) {
        AddPersonDialog(
            onDismiss = { showAddPersonDialog = false },
            onConfirm = { name, color ->
                viewModel.addPerson(name, color)
                showAddPersonDialog = false
            }
        )
    }

    deletingPerson?.let { person ->
        val outstanding = personLoanBalance(person.id, allLoanTransactions)
        if (outstanding != 0.0) {
            val privacy = LocalPrivacyMode.current
            val amount = formatCurrencyOrMask(kotlin.math.abs(outstanding), privacy)
            AlertDialog(
                onDismissRequest = { deletingPerson = null },
                title = { Text("${person.name} still has a balance") },
                text = {
                    Text(
                        (if (outstanding > 0) "${person.name} owes you $amount." else "You owe ${person.name} $amount.") +
                            " Record the repayment as a loan of the opposite kind (" +
                            (if (outstanding > 0) "Loan received" else "Loan given") +
                            ") so the balance reaches zero, then delete the person."
                    )
                },
                confirmButton = { TextButton(onClick = { deletingPerson = null }) { Text("OK") } }
            )
        } else {
            ConfirmDeleteDialog(
                title = "Delete ${person.name}?",
                message = "This removes ${person.name} from your people list. Their settled loan transactions stay in your history. This cannot be undone.",
                onConfirm = { viewModel.deletePerson(person.id) },
                onDismiss = { deletingPerson = null }
            )
        }
    }

    viewingPersonHistory?.let { person ->
        val transactions = allLoanTransactions.filter { it.personId == person.id }
        AlertDialog(
            onDismissRequest = { viewingPersonHistory = null },
            title = { Text("History with ${person.name}") },
            text = {
                if (transactions.isEmpty()) {
                    Text("No transactions recorded yet.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 400.dp)) {
                        items(transactions.sortedByDescending { it.dateTimestamp }) { tx ->
                            val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(tx.dateTimestamp), ZoneId.systemDefault())
                            val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                            val isGiven = tx.type == TransactionType.LOAN_GIVEN
                            ListItem(
                                headlineContent = { Text(tx.concept.ifEmpty { if (isGiven) "Loan Given" else "Loan Received" }) },
                                supportingContent = { Text(buildString {
                                    append(date.format(formatter))
                                    if (tx.note.isNotBlank()) append(" • ").append(tx.note)
                                }) },
                                trailingContent = {
                                    Text(
                                        text = (if (isGiven) "+" else "-") + formatCurrency(tx.amount),
                                        color = if (isGiven) IncomeColor else ExpenseColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingPersonHistory = null }) { Text("Close") }
            }
        )
    }
}

@Composable
fun LoanSummaryCard(persons: List<Person>, transactions: List<com.example.myapplication.data.model.Transaction>) {
    val isPrivacyMode = LocalPrivacyMode.current
    val totalGiven = transactions.filter { it.type == TransactionType.LOAN_GIVEN }.sumOf { it.amount }
    val totalTaken = transactions.filter { it.type == TransactionType.LOAN_TAKEN }.sumOf { it.amount }
    val netBalance = totalGiven - totalTaken

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(CardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Net Loan Balance", style = MaterialTheme.typography.labelMedium)
            Text(
                formatCurrencyOrMask(netBalance, isPrivacyMode),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (netBalance >= 0) IncomeColor else ExpenseColor
            )
            Text(
                if (netBalance >= 0) "You are owed" else "You owe",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Total Given", style = MaterialTheme.typography.labelSmall)
                    Text(formatCurrencyOrMask(totalGiven, isPrivacyMode), color = IncomeColor, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Total Taken", style = MaterialTheme.typography.labelSmall)
                    Text(formatCurrencyOrMask(totalTaken, isPrivacyMode), color = ExpenseColor, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun PersonItem(person: Person, balance: Double, onClick: () -> Unit, onDelete: () -> Unit) {
    val isPrivacyMode = LocalPrivacyMode.current
    val personColor = colorFromHex(person.colorHex)
    ListItem(
        modifier = Modifier.clickable { onClick() },
        headlineContent = { Text(person.name) },
        supportingContent = {
            val text = when {
                isPrivacyMode -> "••••"
                balance > 0 -> "Owes you ${formatCurrency(balance)}"
                balance < 0 -> "You owe ${formatCurrency(-balance)}"
                else -> "Settled"
            }
            Text(text)
        },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(personColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    person.name.take(1).uppercase(),
                    color = readableForegroundOn(personColor),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
            }
        }
    )
}

@Composable
fun AddPersonDialog(onDismiss: () -> Unit, onConfirm: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val colors = listOf("#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50", "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B")
    var selectedColor by remember { mutableStateOf(colors[0]) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Person") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text("Select Color", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    colors.take(8).forEach { color ->
                        val isSelected = selectedColor == color
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clickable { selectedColor = color }
                                .then(
                                    if (isSelected) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp)
                                    else Modifier
                                )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colorFromHex(color), CircleShape)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank()) onConfirm(name, selectedColor) }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
