package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.settings.LocalAppSettings
import com.example.myapplication.util.formatCurrency
import com.example.myapplication.util.formatCurrencyOrMask
import kotlin.math.abs

/**
 * Resolves a human-readable label for a transaction's "what was this for" line.
 * Transfers and loans have no real [Category] (a transfer points at its destination wallet
 * through toWalletId; loans have no category concept at all), so a plain
 * `categories.find { it.id == transaction.categoryId }` always missed for those types and
 * fell back to "Unknown". Centralized here so every screen that displays a transaction list
 * resolves the same label the same way.
 */
fun transactionDisplayLabel(
    transaction: Transaction,
    categories: List<Category>,
    wallets: List<Wallet>,
    subcategories: List<Subcategory> = emptyList()
): String {
    return when (transaction.type) {
        TransactionType.TRANSFER -> {
            val destinationName = wallets.find { it.id == transaction.toWalletId }?.name
            if (destinationName != null) "Transfer to $destinationName" else "Transfer"
        }
        TransactionType.LOAN_GIVEN -> "Lend"
        TransactionType.LOAN_TAKEN -> "Borrow"
        TransactionType.ADJUSTMENT -> "Balance Adjustment"
        else -> {
            val categoryName = categories.find { it.id == transaction.categoryId }?.name ?: "Uncategorized"
            val subcategoryName = subcategories.find { it.id == transaction.subCategoryId }?.name
            if (subcategoryName != null) {
                "$categoryName • $subcategoryName"
            } else {
                categoryName
            }
        }
    }
}

// Constants for consistent styling
val CardCornerRadius = 16.dp
val HeroCardCornerRadius = 24.dp
val IconCornerRadius = 12.dp

// Color Constants for Transaction Types
val IncomeColor = Color(0xFF4CAF50)
val ExpenseColor = Color(0xFFF44336)
val TransferColor = Color(0xFF2196F3)
val LoanColor = Color(0xFF9C27B0)
val NeutralColor = Color.Gray

/**
 * Whether Privacy Mode hides this transaction's amount: an expense of up to [smallAmountLimit] stays visible, every
 * other expense and every income, transfer, loan or balance adjustment is hidden.
 */
fun hiddenInPrivacyMode(transaction: Transaction, smallAmountLimit: Double): Boolean =
    transaction.type != TransactionType.EXPENSE || transaction.amount > smallAmountLimit

@Composable
fun StandardTransactionAmount(
    transaction: Transaction,
    style: TextStyle = MaterialTheme.typography.titleMedium
) {
    val isPrivacyMode = LocalPrivacyMode.current &&
        hiddenInPrivacyMode(transaction, LocalAppSettings.current.privacySmallAmount)
    val isPositive = transaction.amount >= 0
    val color = when (transaction.type) {
        TransactionType.INCOME -> IncomeColor
        TransactionType.EXPENSE -> ExpenseColor
        TransactionType.TRANSFER -> NeutralColor
        TransactionType.LOAN_GIVEN -> ExpenseColor
        TransactionType.LOAN_TAKEN -> IncomeColor
        TransactionType.ADJUSTMENT -> if (isPositive) IncomeColor else ExpenseColor
    }

    val prefix = when (transaction.type) {
        TransactionType.INCOME -> "+"
        TransactionType.EXPENSE -> "-"
        TransactionType.TRANSFER -> ""
        TransactionType.LOAN_GIVEN -> "-"
        TransactionType.LOAN_TAKEN -> "+"
        TransactionType.ADJUSTMENT -> if (isPositive) "+" else "-"
    }

    val amountText = if (transaction.type == TransactionType.TRANSFER) {
        formatCurrency(transaction.amount)
    } else {
        "$prefix${formatCurrency(abs(transaction.amount))}"
    }

    Text(
        text = if (isPrivacyMode) "••••" else amountText,
        color = color,
        fontWeight = FontWeight.Bold,
        style = style
    )
}

/**
 * Shared confirmation dialog for destructive actions. Nothing in the app used to confirm
 * before deleting a wallet/category/person/goal/transaction - every delete icon fired
 * immediately. Routing every delete through this makes "are you sure?" the default instead
 * of an opt-in.
 */
@Composable
fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        action?.invoke()
    }
}

private val MONTH_STEPPER_FORMAT: java.time.format.DateTimeFormatter =
    java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")

/**
 * "‹ October 2026 ›" month selector for a "yyyy-MM" value. When [onReturnToCurrent] is given and
 * the shown month is not the real current month, a "Back to this month" action appears below.
 */
@Composable
fun MonthStepper(
    monthYear: String,
    onMonthChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onReturnToCurrent: (() -> Unit)? = null
) {
    val ym = runCatching { java.time.YearMonth.parse(monthYear) }.getOrDefault(java.time.YearMonth.now())
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { onMonthChange(ym.minusMonths(1).toString()) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
            }
            Text(
                ym.format(MONTH_STEPPER_FORMAT),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { onMonthChange(ym.plusMonths(1).toString()) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
            }
        }
        if (onReturnToCurrent != null && ym != java.time.YearMonth.now()) {
            TextButton(onClick = onReturnToCurrent) { Text("Back to this month") }
        }
    }
}
