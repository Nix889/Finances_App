package com.example.myapplication.ui.screen

import androidx.compose.foundation.background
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
import com.example.myapplication.ui.components.CardCornerRadius
import com.example.myapplication.ui.components.ExpenseColor
import com.example.myapplication.ui.components.IncomeColor
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanManagementScreen(
    viewModel: FinanceViewModel,
    onOpenDrawer: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    var showAddPersonDialog by remember { mutableStateOf(false) }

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
            LoanSummaryCard(monthlyData.persons, monthlyData.transactions)

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item {
                    SectionHeader(
                        title = "People",
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(monthlyData.persons) { person ->
                    val transactions = monthlyData.transactions.filter { it.personId == person.id }
                    val balance = transactions.sumOf { 
                        when (it.type) {
                            TransactionType.LOAN_GIVEN -> it.amount
                            TransactionType.LOAN_TAKEN -> -it.amount
                            else -> 0.0
                        }
                    }

                    PersonItem(
                        person = person,
                        balance = balance,
                        onDelete = { viewModel.deletePerson(person.id) }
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
}

@Composable
fun LoanSummaryCard(persons: List<Person>, transactions: List<com.example.myapplication.data.model.Transaction>) {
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
                String.format(Locale.getDefault(), "$%.2f", netBalance),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (netBalance >= 0) IncomeColor else ExpenseColor
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Total Given", style = MaterialTheme.typography.labelSmall)
                    Text("$%.2f".format(totalGiven), color = IncomeColor, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Total Taken", style = MaterialTheme.typography.labelSmall)
                    Text("$%.2f".format(totalTaken), color = ExpenseColor, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun PersonItem(person: Person, balance: Double, onDelete: () -> Unit) {
    ListItem(
        headlineContent = { Text(person.name) },
        supportingContent = {
            val text = when {
                balance > 0 -> "Owes you $%.2f".format(balance)
                balance < 0 -> "You owe $%.2f".format(-balance)
                else -> "Settled"
            }
            Text(text)
        },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color(android.graphics.Color.parseColor(person.colorHex)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    person.name.take(1).uppercase(),
                    color = Color.White,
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
                    // Just show a few colors for brevity, in real app would be a grid
                    colors.take(8).forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(Color(android.graphics.Color.parseColor(color)), CircleShape)
                                .then(
                                    if (selectedColor == color) Modifier.background(Color.Black.copy(alpha = 0.3f), CircleShape) else Modifier
                                )
                                .padding(4.dp)
                                .background(Color(android.graphics.Color.parseColor(color)), CircleShape)
                        )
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
