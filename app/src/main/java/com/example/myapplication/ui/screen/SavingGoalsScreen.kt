package com.example.myapplication.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.SavingGoal
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.util.formatCurrencyOrMask

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingGoalsScreen(
    viewModel: FinanceViewModel,
    onNavigateBack: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var deletingGoal by remember { mutableStateOf<SavingGoal?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Saving Goals") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Goal")
            }
        }
    ) { padding ->
        if (monthlyData.savingGoals.isEmpty()) {
            EmptyState("No saving goals yet", Modifier.padding(padding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(monthlyData.savingGoals) { goal ->
                    SavingGoalItem(
                        goal = goal,
                        onDelete = { deletingGoal = goal },
                        onUpdate = { viewModel.updateSavingGoal(it) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddSavingGoalDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { name, target ->
                viewModel.addSavingGoal(name, target)
                showAddDialog = false
            }
        )
    }

    deletingGoal?.let { goal ->
        ConfirmDeleteDialog(
            title = "Delete ${goal.name}?",
            message = "This permanently deletes this saving goal and its progress. This cannot be undone.",
            onConfirm = { viewModel.deleteSavingGoal(goal.id) },
            onDismiss = { deletingGoal = null }
        )
    }
}

@Composable
fun SavingGoalItem(
    goal: SavingGoal,
    onDelete: () -> Unit,
    onUpdate: (SavingGoal) -> Unit
) {
    var showUpdateDialog by remember { mutableStateOf(false) }
    val isPrivacyMode = LocalPrivacyMode.current
    val progress = if (goal.targetAmount > 0) (goal.currentAmount / goal.targetAmount).toFloat().coerceIn(0f, 1f) else 0f

    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(goal.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Goal: ${formatCurrencyOrMask(goal.targetAmount, isPrivacyMode)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Row {
                    IconButton(onClick = { showUpdateDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (isPrivacyMode) "•••• saved" else "${formatCurrencyOrMask(goal.currentAmount, isPrivacyMode)} saved",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showUpdateDialog) {
        UpdateSavingGoalAmountDialog(
            currentAmount = goal.currentAmount,
            onDismiss = { showUpdateDialog = false },
            onConfirm = { newAmount ->
                onUpdate(goal.copy(currentAmount = newAmount))
                showUpdateDialog = false
            }
        )
    }
}

@Composable
fun AddSavingGoalDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Saving Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Goal Name") })
                OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Target Amount") })
            }
        },
        confirmButton = {
            val targetValue = target.toDoubleOrNull()
            Button(
                onClick = { onConfirm(name, targetValue ?: 0.0) },
                enabled = name.isNotBlank() && targetValue != null && targetValue > 0.0
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun UpdateSavingGoalAmountDialog(
    currentAmount: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amount by remember { mutableStateOf(currentAmount.toString()) }
    val amountValue = amount.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update Progress") },
        text = {
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("Current Amount Saved") },
                isError = amountValue != null && amountValue < 0.0,
                supportingText = {
                    if (amountValue != null && amountValue < 0.0) Text("Amount can't be negative")
                }
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(amountValue ?: currentAmount) },
                enabled = amountValue != null && amountValue >= 0.0
            ) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
