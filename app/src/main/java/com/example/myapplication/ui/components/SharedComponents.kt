package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.LocalPrivacyMode
import java.util.Locale

// Constants for consistent styling
val CardCornerRadius = 16.dp
val HeroCardCornerRadius = 24.dp
val IconCornerRadius = 12.dp
val ScreenPadding = 16.dp
val ItemSpacing = 12.dp
val SectionSpacing = 24.dp

// Color Constants for Transaction Types
val IncomeColor = Color(0xFF4CAF50)
val ExpenseColor = Color(0xFFF44336)
val TransferColor = Color(0xFF2196F3)
val LoanColor = Color(0xFF9C27B0)
val NeutralColor = Color.Gray

@Composable
fun StandardTransactionAmount(
    transaction: Transaction,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium
) {
    val isPrivacyMode = LocalPrivacyMode.current
    val color = when (transaction.type) {
        TransactionType.INCOME -> IncomeColor
        TransactionType.EXPENSE -> ExpenseColor
        TransactionType.TRANSFER -> NeutralColor
        TransactionType.LOAN_GIVEN -> ExpenseColor
        TransactionType.LOAN_TAKEN -> IncomeColor
    }

    val prefix = when (transaction.type) {
        TransactionType.INCOME -> "+"
        TransactionType.EXPENSE -> "-"
        TransactionType.TRANSFER -> ""
        TransactionType.LOAN_GIVEN -> "-"
        TransactionType.LOAN_TAKEN -> "+"
    }

    Text(
        text = if (isPrivacyMode) "••••" else "$prefix$${String.format(Locale.US, "%.2f", transaction.amount)}",
        color = color,
        fontWeight = FontWeight.Bold,
        style = style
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
