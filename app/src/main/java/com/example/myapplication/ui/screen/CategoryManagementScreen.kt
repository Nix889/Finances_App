package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import com.example.myapplication.ui.components.CardCornerRadius
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.IconCornerRadius
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.ui.viewmodel.CategoriesViewModel
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.util.CategoryIcons
import com.example.myapplication.util.formatAmountInput
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.parseAmountOrNull
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryManagementScreen(
    viewModel: CategoriesViewModel,
    onOpenDrawer: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var selectedTab by remember { mutableStateOf(0) }
    var editingBudgetForCategory by remember { mutableStateOf<String?>(null) }
    var deletingCategory by remember { mutableStateOf<Category?>(null) }

    // Subcategory state
    var addingSubcategoryForParentId by remember { mutableStateOf<String?>(null) }
    var editingSubcategory by remember { mutableStateOf<Subcategory?>(null) }
    var deletingSubcategory by remember { mutableStateOf<Subcategory?>(null) }
    var editingBudgetForSubcategory by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Categories", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Menu")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add Category")
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }) {
                    Text("Expense", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleSmall)
                }
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }) {
                    Text("Income", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleSmall)
                }
            }

            val type = if (selectedTab == 0) TransactionType.EXPENSE else TransactionType.INCOME
            val filteredCategories = monthlyData.categories.filter { it.type == type }

            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredCategories.isEmpty()) {
                    item {
                        EmptyState("No ${if (type == TransactionType.EXPENSE) "expense" else "income"} categories yet. Tap + to add one.")
                    }
                }
                items(filteredCategories) { category ->
                    val budget = monthlyData.getCategoryTotalBudget(category.id)
                    val spent = monthlyData.transactions
                        .filter { it.categoryId == category.id && it.type == TransactionType.EXPENSE }
                        .sumOf { it.amount }

                    val childSubcategories = monthlyData.subcategories.filter { it.categoryId == category.id }

                    CategoryItem(
                        category = category,
                        budget = budget,
                        spent = spent,
                        subcategories = childSubcategories,
                        subcategoryBudgets = monthlyData.subcategoryBudgets,
                        transactions = monthlyData.transactions,
                        onEdit = { editingCategory = category },
                        onDelete = { deletingCategory = category },
                        onSetBudget = { editingBudgetForCategory = category.id },
                        onAddSubcategory = { addingSubcategoryForParentId = category.id },
                        onEditSubcategory = { sub -> editingSubcategory = sub },
                        onDeleteSubcategory = { sub -> deletingSubcategory = sub },
                        onSetSubcategoryBudget = { subId -> editingBudgetForSubcategory = subId }
                    )
                }
            }
        }

        deletingCategory?.let { category ->
            ConfirmDeleteDialog(
                title = "Delete ${category.name}?",
                message = "This removes the category and its budget. Existing transactions that used it will keep showing as \"Uncategorized\" rather than being deleted. This cannot be undone.",
                onConfirm = { viewModel.deleteCategory(category.id) },
                onDismiss = { deletingCategory = null }
            )
        }

        deletingSubcategory?.let { sub ->
            ConfirmDeleteDialog(
                title = "Delete ${sub.name}?",
                message = "Existing transactions in this subcategory will fall back to General under the parent category. This cannot be undone.",
                onConfirm = { viewModel.deleteSubcategory(sub.id) },
                onDismiss = { deletingSubcategory = null }
            )
        }

        if (showAddDialog || editingCategory != null) {
            CategoryEditDialog(
                category = editingCategory,
                defaultType = if (selectedTab == 0) TransactionType.EXPENSE else TransactionType.INCOME,
                onDismiss = { 
                    showAddDialog = false
                    editingCategory = null
                },
                onConfirm = { name, icon, color, type ->
                    if (editingCategory != null) {
                        viewModel.updateCategory(editingCategory!!.copy(name = name, iconName = icon, colorHex = color, type = type))
                    } else {
                        viewModel.addCategory(name, icon, color, type)
                    }
                    showAddDialog = false
                    editingCategory = null
                }
            )
        }

        if (addingSubcategoryForParentId != null || editingSubcategory != null) {
            val parentCategoryId = addingSubcategoryForParentId ?: editingSubcategory?.categoryId ?: ""
            SubcategoryEditDialog(
                subcategory = editingSubcategory,
                onDismiss = {
                    addingSubcategoryForParentId = null
                    editingSubcategory = null
                },
                onConfirm = { name, iconName ->
                    if (editingSubcategory != null) {
                        viewModel.updateSubcategory(editingSubcategory!!.copy(name = name, iconName = iconName))
                    } else {
                        viewModel.addSubcategory(name, parentCategoryId, iconName)
                    }
                    addingSubcategoryForParentId = null
                    editingSubcategory = null
                }
            )
        }

        if (editingBudgetForCategory != null) {
            val categoryId = editingBudgetForCategory!!
            val currentBudget = monthlyData.categoryBudgets[categoryId] ?: 0.0
            
            BudgetEditDialog(
                title = "Set Monthly Category Budget",
                currentBudget = currentBudget,
                onDismiss = { editingBudgetForCategory = null },
                onConfirm = { newBudget ->
                    viewModel.updateCategoryBudget(categoryId, newBudget)
                    editingBudgetForCategory = null
                }
            )
        }

        if (editingBudgetForSubcategory != null) {
            val subId = editingBudgetForSubcategory!!
            val subcategory = monthlyData.subcategories.find { it.id == subId }
            val parentCategoryId = subcategory?.categoryId ?: ""
            val catTotalBudget = monthlyData.getCategoryTotalBudget(parentCategoryId)
            val currentBudget = monthlyData.subcategoryBudgets[subId] ?: 0.0
            val currentPct = monthlyData.subcategoryBudgetPercentages[subId]

            SubcategoryBudgetEditDialog(
                subcategoryName = subcategory?.name ?: "Subcategory",
                categoryTotalBudget = catTotalBudget,
                currentBudget = currentBudget,
                currentPercentage = currentPct,
                onDismiss = { editingBudgetForSubcategory = null },
                onConfirm = { newBudget, newPct ->
                    viewModel.updateSubcategoryBudget(subId, newBudget, newPct)
                    editingBudgetForSubcategory = null
                }
            )
        }
    }
}

@Composable
fun CategoryItem(
    category: Category,
    budget: Double,
    spent: Double,
    subcategories: List<Subcategory>,
    subcategoryBudgets: Map<String, Double>,
    transactions: List<Transaction>,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSetBudget: () -> Unit,
    onAddSubcategory: () -> Unit,
    onEditSubcategory: (Subcategory) -> Unit,
    onDeleteSubcategory: (Subcategory) -> Unit,
    onSetSubcategoryBudget: (String) -> Unit
) {
    val color = colorFromHex(category.colorHex)
    val isPrivacyMode = LocalPrivacyMode.current
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardCornerRadius)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).clickable { expanded = !expanded }
                ) {
                    Surface(
                        shape = RoundedCornerShape(IconCornerRadius),
                        color = color.copy(alpha = 0.2f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(CategoryIcons.getIconByName(category.iconName), contentDescription = null, tint = color)
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(category.name, fontWeight = FontWeight.Medium)
                        if (subcategories.isNotEmpty()) {
                            Text("${subcategories.size} subcategories", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand"
                        )
                    }
                }
                Row {
                    if (category.type == TransactionType.EXPENSE) {
                        IconButton(onClick = onSetBudget) { Icon(Icons.Default.Adjust, contentDescription = "Set Budget") }
                    }
                    IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                    IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
                }
            }

            if (category.type == TransactionType.EXPENSE && budget > 0) {
                val progress = (spent / budget).toFloat().coerceIn(0f, 1f)
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = if (progress > 0.9f) MaterialTheme.colorScheme.error else color,
                    trackColor = color.copy(alpha = 0.1f),
                    strokeCap = StrokeCap.Round
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val spentText = if (isPrivacyMode) "••••" else formatCurrency(spent)
                    val budgetText = if (isPrivacyMode) "••••" else formatCurrency(budget)
                    Text("$spentText of $budgetText", style = MaterialTheme.typography.bodySmall)
                    Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                }
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(8.dp))

                Text("Subcategories", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)

                if (subcategories.isEmpty()) {
                    Text("No subcategories defined.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                } else {
                    subcategories.forEach { sub ->
                        val subSpent = transactions
                            .filter { it.categoryId == category.id && it.subCategoryId == sub.id && it.type == TransactionType.EXPENSE }
                            .sumOf { it.amount }
                        val subBudget = subcategoryBudgets[sub.id] ?: 0.0

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    CategoryIcons.getIconByName(sub.iconName ?: "Category"),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = color
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(sub.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    if (subBudget > 0) {
                                        val spentStr = if (isPrivacyMode) "••••" else formatCurrency(subSpent)
                                        val subBudStr = if (isPrivacyMode) "••••" else formatCurrency(subBudget)
                                        Text("$spentStr of $subBudStr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            Row {
                                if (category.type == TransactionType.EXPENSE) {
                                    IconButton(onClick = { onSetSubcategoryBudget(sub.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Adjust, contentDescription = "Set Sub-budget", modifier = Modifier.size(16.dp))
                                    }
                                }
                                if (sub.name != "General") {
                                    IconButton(onClick = { onEditSubcategory(sub) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit Subcategory", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onDeleteSubcategory(sub) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete Subcategory", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                TextButton(onClick = onAddSubcategory, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Subcategory")
                }
            }
        }
    }
}

@Composable
fun SubcategoryEditDialog(
    subcategory: Subcategory?,
    onDismiss: () -> Unit,
    onConfirm: (String, String?) -> Unit
) {
    var name by remember { mutableStateOf(subcategory?.name ?: "") }
    var selectedIconName by remember { mutableStateOf(subcategory?.iconName ?: "Category") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (subcategory == null) "New Subcategory" else "Edit Subcategory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subcategory Name") },
                    singleLine = true
                )

                Text("Icon (Optional)")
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
                onClick = { onConfirm(name, selectedIconName) },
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
fun SubcategoryBudgetEditDialog(
    subcategoryName: String,
    categoryTotalBudget: Double,
    currentBudget: Double,
    currentPercentage: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double, Double?) -> Unit
) {
    var isPercentageMode by remember { mutableStateOf(currentPercentage != null) }
    var numericStr by remember { mutableStateOf(if (currentBudget > 0) formatAmountInput(currentBudget) else "") }
    var percentageStr by remember { mutableStateOf(if (currentPercentage != null && currentPercentage > 0) formatAmountInput(currentPercentage) else "") }
    val numericParsed = parseAmountOrNull(numericStr)
    val percentageParsed = parseAmountOrNull(percentageStr)?.takeIf { it <= 100.0 }
    val canSave = if (isPercentageMode) percentageParsed != null else numericParsed != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set Subcategory Budget: $subcategoryName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                            val num = parseAmountOrNull(input) ?: 0.0
                            if (categoryTotalBudget > 0) {
                                percentageStr = String.format(Locale.US, "%.1f", (num / categoryTotalBudget) * 100)
                            }
                        },
                        label = { Text("Budget Amount ($)") },
                        singleLine = true,
                        isError = numericStr.isNotBlank() && numericParsed == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    if (categoryTotalBudget > 0 && numericStr.isNotBlank()) {
                        val num = parseAmountOrNull(numericStr) ?: 0.0
                        val computedPct = (num / categoryTotalBudget) * 100
                        Text("≈ ${String.format(Locale.US, "%.1f", computedPct)}% of category total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    OutlinedTextField(
                        value = percentageStr,
                        onValueChange = { input ->
                            percentageStr = input
                            val pct = parseAmountOrNull(input) ?: 0.0
                            if (categoryTotalBudget > 0) {
                                numericStr = String.format(Locale.US, "%.2f", categoryTotalBudget * (pct / 100.0))
                            }
                        },
                        label = { Text("Category Share (%)") },
                        singleLine = true,
                        isError = percentageStr.isNotBlank() && percentageParsed == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    if (categoryTotalBudget > 0 && percentageStr.isNotBlank()) {
                        val pct = parseAmountOrNull(percentageStr) ?: 0.0
                        val computedAmt = categoryTotalBudget * (pct / 100.0)
                        Text("≈ ${formatCurrency(computedAmt)} of category total (${formatCurrency(categoryTotalBudget)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (categoryTotalBudget <= 0) {
                        Text("Set other subcategory budgets first to establish category total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = canSave, onClick = {
                val num = parseAmountOrNull(numericStr) ?: 0.0
                val pct = percentageParsed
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
fun BudgetEditDialog(
    title: String = "Set Monthly Budget",
    currentBudget: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var budgetStr by remember { mutableStateOf(if (currentBudget > 0) formatAmountInput(currentBudget) else "") }
    val parsed = parseAmountOrNull(budgetStr)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = budgetStr,
                onValueChange = { budgetStr = it },
                label = { Text("Budget Amount") },
                singleLine = true,
                isError = budgetStr.isNotBlank() && parsed == null,
                supportingText = if (budgetStr.isNotBlank() && parsed == null) {
                    { Text("Enter a valid amount") }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(parsed ?: return@Button) }, enabled = parsed != null) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (currentBudget > 0) {
                    TextButton(onClick = { onConfirm(0.0) }) { Text("Remove budget") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun CategoryEditDialog(
    category: Category?,
    defaultType: TransactionType,
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, TransactionType) -> Unit
) {
    var name by remember { mutableStateOf(category?.name ?: "") }
    var selectedType by remember { mutableStateOf(category?.type ?: defaultType) }
    var selectedIconName by remember { mutableStateOf(category?.iconName ?: "Category") }
    val colors = listOf(
        "#F44336", "#E91E63", "#9C27B0", "#673AB7", "#3F51B5", "#2196F3", "#03A9F4", "#00BCD4", "#009688", "#4CAF50",
        "#8BC34A", "#CDDC39", "#FFEB3B", "#FFC107", "#FF9800", "#FF5722", "#795548", "#9E9E9E", "#607D8B"
    )
    var selectedColor by remember { mutableStateOf(category?.colorHex ?: colors[0]) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (category == null) "New Category" else "Edit Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedType == TransactionType.EXPENSE,
                        onClick = { selectedType = TransactionType.EXPENSE },
                        label = { Text("Expense") }
                    )
                    FilterChip(
                        selected = selectedType == TransactionType.INCOME,
                        onClick = { selectedType = TransactionType.INCOME },
                        label = { Text("Income") }
                    )
                }

                Text("Color")
                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(colors) { color ->
                        val isSelected = selectedColor == color
                        Surface(
                            modifier = Modifier.size(32.dp).clickable { selectedColor = color },
                            shape = RoundedCornerShape(16.dp),
                            color = colorFromHex(color),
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
                onClick = { onConfirm(name, selectedIconName, selectedColor, selectedType) },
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
