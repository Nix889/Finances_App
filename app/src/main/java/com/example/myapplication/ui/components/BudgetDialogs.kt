package com.example.myapplication.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.util.AmountInput
import com.example.myapplication.util.CurrencyConfig
import com.example.myapplication.util.MathEvaluator
import com.example.myapplication.util.formatAmountInput
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.round
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Sets a budget amount with the calculator keypad used for transactions, so a budget can be typed as `300+120`.
 *
 * @param onConfirm the amount (0 or more)
 * @param onRemove when given, a "Remove budget" button that clears it
 */
@Composable
fun BudgetAmountDialog(
    title: String,
    currentBudget: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
    onRemove: (() -> Unit)? = null
) {
    var expression by remember { mutableStateOf(if (currentBudget > 0) formatAmountInput(currentBudget) else "") }
    val value = MathEvaluator.evaluate(expression).round()
    val hasOperator = expression.any { it in "+-*/" }
    val canSave = expression.isNotEmpty() && AmountInput.isComplete(expression) && value >= 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    CurrencyConfig.symbol + expression.replace("*", "×").ifEmpty { "0" },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (expression.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
                if (hasOperator && AmountInput.isComplete(expression)) {
                    Text("= ${formatCurrency(value)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                NumericKeypad(
                    currentValue = expression,
                    onValueChange = { expression = it },
                    onEquals = {
                        if (AmountInput.isComplete(expression) && value > 0.0) {
                            expression = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                        }
                    }
                )
            }
        },
        confirmButton = { Button(onClick = { onConfirm(value) }, enabled = canSave) { Text("Save") } },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onRemove != null && currentBudget > 0) TextButton(onClick = onRemove) { Text("Remove budget") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

/**
 * The new month starts without budgets. This lists last month's subcategory budgets so the user keeps the ones
 * they want (all start checked) and can change an amount before applying them.
 *
 * @param onApply the chosen budgets: subcategory id -> amount
 */
@Composable
fun BudgetRolloverDialog(
    month: String,
    offer: List<SubcategoryBudget>,
    categories: List<Category>,
    subcategories: List<Subcategory>,
    onApply: (Map<String, Double>) -> Unit,
    onSkip: () -> Unit
) {
    val names = remember(categories, subcategories) {
        val categoryNames = categories.associate { it.id to it.name }
        subcategories.associate { sub ->
            sub.id to if (sub.name == "General") categoryNames[sub.categoryId].orEmpty() else "${categoryNames[sub.categoryId].orEmpty()} · ${sub.name}"
        }
    }
    // Budgets of subcategories that no longer exist are not offered.
    val rows = remember(offer, names) { offer.filter { it.subCategoryId in names } }
    val checked = remember(rows) { mutableStateMapOf<String, Boolean>().apply { rows.forEach { put(it.subCategoryId, true) } } }
    val amounts = remember(rows) { mutableStateMapOf<String, Double>().apply { rows.forEach { put(it.subCategoryId, it.budgetAmount) } } }
    var editing by remember { mutableStateOf<String?>(null) }
    val total = rows.filter { checked[it.subCategoryId] == true }.sumOf { amounts[it.subCategoryId] ?: 0.0 }.round()

    AlertDialog(
        onDismissRequest = onSkip,
        icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Budgets for $month") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A new month starts empty. Keep the budgets you want from last month; tap an amount to change it.", style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(rows, key = { it.subCategoryId }) { row ->
                        val id = row.subCategoryId
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked[id] == true, onCheckedChange = { checked[id] = it })
                            Text(names.getValue(id), modifier = Modifier.weight(1f))
                            Text(
                                formatCurrency(amounts[id] ?: row.budgetAmount),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { editing = id }.padding(8.dp)
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total", fontWeight = FontWeight.Bold)
                    Text(formatCurrency(total), fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(rows.filter { checked[it.subCategoryId] == true }.associate { it.subCategoryId to (amounts[it.subCategoryId] ?: it.budgetAmount) }) },
                enabled = total > 0.0
            ) { Text("Use these") }
        },
        dismissButton = { TextButton(onClick = onSkip) { Text("Start empty") } }
    )

    editing?.let { id ->
        BudgetAmountDialog(
            title = names[id].orEmpty(),
            currentBudget = amounts[id] ?: 0.0,
            onDismiss = { editing = null },
            onConfirm = { value ->
                amounts[id] = value
                editing = null
            }
        )
    }
}
