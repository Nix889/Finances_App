package com.example.myapplication.ui.screen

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
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.SavingCategory
import com.example.myapplication.data.model.SavingGoal
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.formatCurrencyOrMask
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingGoalsScreen(
    viewModel: FinanceViewModel,
    onNavigateBack: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsState()
    val contributions by viewModel.savingGoalContributions.collectAsState()
    var showAddGoalDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<SavingCategory?>(null) }
    var editingCategoryBudget by remember { mutableStateOf<SavingCategory?>(null) }
    var deletingCategory by remember { mutableStateOf<SavingCategory?>(null) }
    var deletingGoal by remember { mutableStateOf<SavingGoal?>(null) }

    val savingsPool = monthlyData.getAvailableSavingsPool()
    val totalBalance = monthlyData.getTotalLiquidBalance()
    val totalExpenseBudget = monthlyData.getTotalExpenseBudget()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Savings & Goals") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showAddCategoryDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add Savings Subcategory")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddGoalDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Goal")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // General Savings Credit Overview Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("General Savings Credit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(formatCurrencyOrMask(savingsPool, LocalPrivacyMode.current), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        }
                        Text("Available from Total Balance (${formatCurrency(totalBalance)}) minus Expense Budget (${formatCurrency(totalExpenseBudget)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Savings Subcategories", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showAddCategoryDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Subcategory")
                    }
                }
            }

            items(monthlyData.savingCategories) { category ->
                val catBudget = monthlyData.getSavingCategoryBudget(category.id)
                val catGoals = monthlyData.savingGoals.filter { it.savingCategoryId == category.id }
                val catSpentOrSaved = catGoals.sumOf { it.currentAmount + (contributions[it.id] ?: 0.0) }

                SavingCategoryCard(
                    category = category,
                    budget = catBudget,
                    saved = catSpentOrSaved,
                    goals = catGoals,
                    contributions = contributions,
                    savingsPool = savingsPool,
                    onEditCategory = { editingCategory = category },
                    onDeleteCategory = { deletingCategory = category },
                    onEditBudget = { editingCategoryBudget = category },
                    onDeleteGoal = { goal -> deletingGoal = goal },
                    onUpdateGoal = { goal -> viewModel.updateSavingGoal(goal) }
                )
            }
        }
    }

    if (showAddGoalDialog) {
        AddSavingGoalDialog(
            categories = monthlyData.savingCategories,
            onDismiss = { showAddGoalDialog = false },
            onConfirm = { name, target, catId ->
                viewModel.addSavingGoal(name, target, catId)
                showAddGoalDialog = false
            }
        )
    }

    if (showAddCategoryDialog) {
        SavingCategoryEditDialog(
            category = null,
            onDismiss = { showAddCategoryDialog = false },
            onConfirm = { name, icon, color ->
                viewModel.addSavingCategory(name, icon, color)
                showAddCategoryDialog = false
            }
        )
    }

    editingCategory?.let { category ->
        SavingCategoryEditDialog(
            category = category,
            onDismiss = { editingCategory = null },
            onConfirm = { name, icon, color ->
                viewModel.updateSavingCategory(category.copy(name = name, iconName = icon, colorHex = color))
                editingCategory = null
            }
        )
    }

    editingCategoryBudget?.let { category ->
        val currentBudget = monthlyData.savingCategoryBudgets[category.id] ?: 0.0
        val currentPct = monthlyData.savingCategoryBudgetPercentages[category.id]
        SavingCategoryBudgetDialog(
            categoryName = category.name,
            savingsPool = savingsPool,
            currentBudget = currentBudget,
            currentPercentage = currentPct,
            onDismiss = { editingCategoryBudget = null },
            onConfirm = { newBudget, newPct ->
                viewModel.updateSavingCategoryBudget(category.id, newBudget, newPct)
                editingCategoryBudget = null
            }
        )
    }

    deletingCategory?.let { category ->
        ConfirmDeleteDialog(
            title = "Delete ${category.name}?",
            message = "This permanently deletes this savings subcategory and any unassigned budgets. Goals inside it will be unlinked. This cannot be undone.",
            onConfirm = { viewModel.deleteSavingCategory(category.id) },
            onDismiss = { deletingCategory = null }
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
fun SavingCategoryCard(
    category: SavingCategory,
    budget: Double,
    saved: Double,
    goals: List<SavingGoal>,
    contributions: Map<String, Double>,
    savingsPool: Double,
    onEditCategory: () -> Unit,
    onDeleteCategory: () -> Unit,
    onEditBudget: () -> Unit,
    onDeleteGoal: (SavingGoal) -> Unit,
    onUpdateGoal: (SavingGoal) -> Unit
) {
    val isPrivacyMode = LocalPrivacyMode.current
    val progress = if (budget > 0) (saved / budget).toFloat().coerceIn(0f, 1f) else 0f
    val color = try { Color(android.graphics.Color.parseColor(category.colorHex)) } catch (e: Exception) { MaterialTheme.colorScheme.primary }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = color.copy(alpha = 0.2f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(CategoryIcons.getIconByName(category.iconName), contentDescription = null, tint = color)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(category.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Allocated: ${formatCurrencyOrMask(budget, isPrivacyMode)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row {
                    IconButton(onClick = onEditBudget, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Adjust, contentDescription = "Allocate Budget", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEditCategory, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Subcategory Name & Appearance", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDeleteCategory, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Subcategory", modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (budget > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = color,
                    trackColor = color.copy(alpha = 0.1f),
                    strokeCap = StrokeCap.Round
                )
            }

            if (goals.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Saving Goals", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                goals.forEach { goal ->
                    SavingGoalSubItem(goal = goal, linked = contributions[goal.id] ?: 0.0, onDelete = { onDeleteGoal(goal) }, onUpdate = onUpdateGoal)
                }
            } else {
                Text("No goals in this subcategory yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SavingGoalSubItem(
    goal: SavingGoal,
    /** Net amount from transactions linked to this goal; added to the manual [SavingGoal.currentAmount]. */
    linked: Double,
    onDelete: () -> Unit,
    onUpdate: (SavingGoal) -> Unit
) {
    var showUpdateDialog by remember { mutableStateOf(false) }
    val isPrivacyMode = LocalPrivacyMode.current
    val progress = goal.currentAmount + linked
    val isAchieved = progress >= goal.targetAmount

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(goal.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (isAchieved) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            "Goal Achieved! 🎉",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Text(
                "${formatCurrencyOrMask(progress, isPrivacyMode)} of ${formatCurrencyOrMask(goal.targetAmount, isPrivacyMode)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row {
            IconButton(onClick = { showUpdateDialog = true }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Edit, contentDescription = "Edit Progress", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Goal", modifier = Modifier.size(16.dp))
            }
        }
    }

    if (showUpdateDialog) {
        UpdateSavingGoalAmountDialog(
            currentAmount = progress,
            onDismiss = { showUpdateDialog = false },
            onConfirm = { newTotal ->
                // The user types the total they want shown; linked transactions stay on top of the manual base.
                onUpdate(goal.copy(currentAmount = newTotal - linked))
                showUpdateDialog = false
            }
        )
    }
}

@Composable
fun SavingCategoryEditDialog(
    category: SavingCategory?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(category?.name ?: "") }
    var selectedIconName by remember { mutableStateOf(category?.iconName ?: "Savings") }
    val colors = listOf(
        "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50",
        "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B"
    )
    var selectedColor by remember { mutableStateOf(category?.colorHex ?: colors[9]) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (category == null) "New Savings Subcategory" else "Edit Savings Subcategory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subcategory Name") },
                    singleLine = true
                )

                Text("Color")
                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(colors) { color ->
                        val isSelected = selectedColor == color
                        Surface(
                            modifier = Modifier.size(32.dp).clickable { selectedColor = color },
                            shape = RoundedCornerShape(16.dp),
                            color = Color(android.graphics.Color.parseColor(color)),
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
                        ) {}
                    }
                }

                Text("Icon")
                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoryIcons.iconList) { (iconName, iconVector) ->
                        val isSelected = selectedIconName == iconName
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedIconName = iconName },
                            label = { Icon(iconVector, contentDescription = iconName, modifier = Modifier.size(20.dp)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, selectedIconName, selectedColor) },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SavingCategoryBudgetDialog(
    categoryName: String,
    savingsPool: Double,
    currentBudget: Double,
    currentPercentage: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double?) -> Unit
) {
    var isPercentageMode by remember { mutableStateOf(currentPercentage != null) }
    var numericStr by remember { mutableStateOf(if (currentBudget > 0) currentBudget.toString() else "") }
    var percentageStr by remember { mutableStateOf(if (currentPercentage != null && currentPercentage > 0) currentPercentage.toString() else "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Allocate Savings Subcategory: $categoryName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !isPercentageMode,
                        onClick = { isPercentageMode = false },
                        label = { Text("Numeric ($)") }
                    )
                    FilterChip(
                        selected = isPercentageMode,
                        onClick = { isPercentageMode = true },
                        label = { Text("Percentage (%)") }
                    )
                }

                if (!isPercentageMode) {
                    OutlinedTextField(
                        value = numericStr,
                        onValueChange = { input ->
                            numericStr = input
                            val num = input.toDoubleOrNull() ?: 0.0
                            if (savingsPool > 0) {
                                percentageStr = String.format(Locale.US, "%.1f", (num / savingsPool) * 100)
                            }
                        },
                        label = { Text("Allocation Amount ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                } else {
                    OutlinedTextField(
                        value = percentageStr,
                        onValueChange = { input ->
                            percentageStr = input
                            val pct = input.toDoubleOrNull() ?: 0.0
                            if (savingsPool > 0) {
                                numericStr = String.format(Locale.US, "%.2f", savingsPool * (pct / 100.0))
                            }
                        },
                        label = { Text("Savings Credit Share (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val num = numericStr.toDoubleOrNull() ?: 0.0
                val pct = percentageStr.toDoubleOrNull()
                onConfirm(num, if (isPercentageMode) pct else null)
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddSavingGoalDialog(
    categories: List<SavingCategory>,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf(categories.firstOrNull()?.id ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Saving Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Goal Name") })
                OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Target Amount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

                Text("Savings Subcategory", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat ->
                        val isSelected = cat.id == selectedCategoryId
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedCategoryId = cat.id },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            val targetValue = target.toDoubleOrNull()
            Button(
                onClick = { onConfirm(name, targetValue ?: 0.0, selectedCategoryId) },
                enabled = name.isNotBlank() && targetValue != null && targetValue > 0.0 && selectedCategoryId.isNotBlank()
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
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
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
