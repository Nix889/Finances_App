package com.example.myapplication.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.components.ExpenseColor
import com.example.myapplication.ui.components.IncomeColor
import com.example.myapplication.ui.components.LoanColor
import com.example.myapplication.ui.components.TransferColor
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.ui.viewmodel.FinanceViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEntryScreen(
    viewModel: FinanceViewModel,
    onNavigateBack: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    
    // rememberSaveable (not remember) so a half-filled entry survives rotation or the OS
    // reclaiming the process while the app is backgrounded, instead of silently vanishing.
    var amount by rememberSaveable { mutableStateOf("") }
    var concept by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var selectedType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    var selectedWalletId by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf("") }
    var selectedPersonId by rememberSaveable { mutableStateOf("") }
    var toWalletId by rememberSaveable { mutableStateOf("") }

    // Initialize defaults
    LaunchedEffect(monthlyData.wallets) {
        if (selectedWalletId.isEmpty() && monthlyData.wallets.isNotEmpty()) {
            selectedWalletId = monthlyData.wallets.first().id
        }
    }

    // Set default category when list is available
    LaunchedEffect(monthlyData.categories, selectedType) {
        val filtered = monthlyData.categories.filter { it.type == selectedType }
        if (selectedCategoryId.isEmpty() || monthlyData.categories.none { it.id == selectedCategoryId && it.type == selectedType }) {
            selectedCategoryId = filtered.firstOrNull()?.id ?: ""
        }
    }

    LaunchedEffect(selectedCategoryId) {
        if (selectedType != TransactionType.TRANSFER && selectedType != TransactionType.LOAN_GIVEN && selectedType != TransactionType.LOAN_TAKEN) {
            monthlyData.categories.find { it.id == selectedCategoryId }?.let {
                concept = it.name
            }
        }
    }

    LaunchedEffect(selectedType) {
        when (selectedType) {
            TransactionType.TRANSFER -> concept = "Transfer"
            TransactionType.LOAN_GIVEN -> {
                val person = monthlyData.persons.find { it.id == selectedPersonId }
                concept = if (person != null) "Loan to ${person.name}" else "Loan given"
            }
            TransactionType.LOAN_TAKEN -> {
                val person = monthlyData.persons.find { it.id == selectedPersonId }
                concept = if (person != null) "Loan from ${person.name}" else "Loan received"
            }
            else -> {
                monthlyData.categories.find { it.id == selectedCategoryId }?.let {
                    concept = it.name
                }
            }
        }
    }

    LaunchedEffect(selectedPersonId) {
        if (selectedType == TransactionType.LOAN_GIVEN) {
            monthlyData.persons.find { it.id == selectedPersonId }?.let {
                concept = "Loan to ${it.name}"
            }
        } else if (selectedType == TransactionType.LOAN_TAKEN) {
            monthlyData.persons.find { it.id == selectedPersonId }?.let {
                concept = "Loan from ${it.name}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        text = when(selectedType) {
                            TransactionType.TRANSFER -> "New Transfer"
                            TransactionType.LOAN_GIVEN -> "Lend Money"
                            TransactionType.LOAN_TAKEN -> "Borrow Money"
                            else -> "New Transaction"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Amount Field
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
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                singleLine = true
            )

            // Concept Field
            OutlinedTextField(
                value = concept,
                onValueChange = { concept = it },
                label = { Text("Concept") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            // Type Selector
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TransactionTypeButton(
                    text = "Expense",
                    isSelected = selectedType == TransactionType.EXPENSE,
                    onClick = { selectedType = TransactionType.EXPENSE },
                    color = ExpenseColor,
                    modifier = Modifier.weight(1f)
                )
                TransactionTypeButton(
                    text = "Income",
                    isSelected = selectedType == TransactionType.INCOME,
                    onClick = { selectedType = TransactionType.INCOME },
                    color = IncomeColor,
                    modifier = Modifier.weight(1f)
                )
                TransactionTypeButton(
                    text = "Transfer",
                    isSelected = selectedType == TransactionType.TRANSFER,
                    onClick = { selectedType = TransactionType.TRANSFER },
                    color = TransferColor,
                    modifier = Modifier.weight(1f)
                )
                TransactionTypeButton(
                    text = "Lend",
                    isSelected = selectedType == TransactionType.LOAN_GIVEN,
                    onClick = { selectedType = TransactionType.LOAN_GIVEN },
                    color = LoanColor,
                    modifier = Modifier.weight(1f)
                )
                TransactionTypeButton(
                    text = "Borrow",
                    isSelected = selectedType == TransactionType.LOAN_TAKEN,
                    onClick = { selectedType = TransactionType.LOAN_TAKEN },
                    color = LoanColor,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(if (selectedType == TransactionType.TRANSFER) "From Wallet" else "Select Wallet", style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(monthlyData.wallets) { wallet ->
                    val isSelected = wallet.id == selectedWalletId
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedWalletId = wallet.id },
                        label = { Text(wallet.name) },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else null
                    )
                }
            }

            if (selectedType == TransactionType.TRANSFER) {
                Text("To Wallet", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(monthlyData.wallets) { wallet ->
                        if (wallet.id != selectedWalletId) {
                            val isSelected = wallet.id == toWalletId
                            FilterChip(
                                selected = isSelected,
                                onClick = { toWalletId = wallet.id },
                                label = { Text(wallet.name) },
                                leadingIcon = if (isSelected) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else null
                            )
                        }
                    }
                }
            } else if (selectedType == TransactionType.LOAN_GIVEN || selectedType == TransactionType.LOAN_TAKEN) {
                Text("Select Person", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(monthlyData.persons) { person ->
                        val isSelected = person.id == selectedPersonId
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedPersonId = person.id },
                            label = { Text(person.name) },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            } else null
                        )
                    }
                }
            } else {
                Text("Select Category", style = MaterialTheme.typography.titleMedium)
                val filteredCategories = monthlyData.categories.filter { it.type == selectedType }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    filteredCategories.forEach { category ->
                        val isSelected = category.id == selectedCategoryId
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedCategoryId = category.id },
                            label = { Text(category.name) },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            } else null
                        )
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (Optional)") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = {
                    val amt = amount.toDoubleOrNull() ?: 0.0
                    when (selectedType) {
                        TransactionType.TRANSFER -> {
                            if (amt > 0 && selectedWalletId.isNotEmpty() && toWalletId.isNotEmpty()) {
                                viewModel.addTransfer(amt, note, selectedWalletId, toWalletId)
                                onNavigateBack()
                            }
                        }
                        TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> {
                            if (amt > 0 && selectedWalletId.isNotEmpty() && selectedPersonId.isNotEmpty()) {
                                // No real Category applies to a loan - categoryId is left blank
                                // rather than a magic "LOAN" string; transactionDisplayLabel()
                                // special-cases LOAN_GIVEN/LOAN_TAKEN for display everywhere.
                                viewModel.addTransaction(amt, note, "", selectedWalletId, selectedType, selectedPersonId, concept = concept)
                                onNavigateBack()
                            }
                        }
                        else -> {
                            if (amt > 0 && selectedWalletId.isNotEmpty() && selectedCategoryId.isNotEmpty()) {
                                viewModel.addTransaction(amt, note, selectedCategoryId, selectedWalletId, selectedType, concept = concept)
                                onNavigateBack()
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(16.dp),
                enabled = concept.isNotBlank() && when (selectedType) {
                    TransactionType.TRANSFER -> amount.isNotEmpty() && selectedWalletId.isNotEmpty() && toWalletId.isNotEmpty()
                    TransactionType.LOAN_GIVEN, TransactionType.LOAN_TAKEN -> amount.isNotEmpty() && selectedWalletId.isNotEmpty() && selectedPersonId.isNotEmpty()
                    else -> amount.isNotEmpty() && selectedWalletId.isNotEmpty() && selectedCategoryId.isNotEmpty()
                }
            ) {
                Text("Confirm", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun TransactionTypeButton(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) color else color.copy(alpha = 0.1f),
        contentColor = if (isSelected) Color.White else color,
        border = if (isSelected) null else androidx.compose.foundation.BorderStroke(1.dp, color)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontWeight = FontWeight.Bold)
        }
    }
}
